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
import androidx.compose.foundation.selection.*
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource as str
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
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

val Tile = RoundedCornerShape(12.dp)
private val Ink = Color.Black
private val day =
    lightColorScheme(
        // The accent as text, icons and thin lines. Large fills use [brand].
        primary = Color(0xff6418ff),
        onPrimary = Color.White,
        primaryContainer = Color(0xffe4ff80),
        onPrimaryContainer = Ink,
        secondary = Ink,
        onSecondary = Color.White,
        secondaryContainer = Color(0xfff5f5f5),
        onSecondaryContainer = Ink,
        tertiary = Color(0xff6418ff),
        onTertiary = Color.White,
        background = Color.White,
        surface = Color.White,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color.White,
        surfaceContainer = Color(0xfff5f5f5),
        surfaceContainerHigh = Color.White,
        surfaceContainerHighest = Color(0xffe6e6e6),
        surfaceVariant = Color(0xfff5f5f5),
        onBackground = Ink,
        onSurface = Ink,
        onSurfaceVariant = Color(0xff5c5c5c),
        outlineVariant = Color(0xffe6e6e6),
        outline = Color(0xff7a7a7a),
        error = Color(0xffc4122e),
        errorContainer = Color(0xffffe8ea),
        onErrorContainer = Color(0xffa30e25),
    )
private val night =
    darkColorScheme(
        primary = Color(0xffb79bff),
        onPrimary = Ink,
        primaryContainer = Color(0xff33147a),
        onPrimaryContainer = Color.White,
        secondary = Color.White,
        onSecondary = Ink,
        secondaryContainer = Color(0xff1a1a1a),
        onSecondaryContainer = Color.White,
        tertiary = Color(0xffb79bff),
        onTertiary = Ink,
        background = Color.Black,
        surface = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color(0xff1a1a1a),
        surfaceContainer = Color(0xff1a1a1a),
        surfaceContainerHigh = Color(0xff1a1a1a),
        surfaceContainerHighest = Color(0xff2a2a2a),
        surfaceVariant = Color(0xff1a1a1a),
        onBackground = Color.White,
        onSurface = Color.White,
        onSurfaceVariant = Color(0xffababab),
        outlineVariant = Color(0xff2a2a2a),
        outline = Color(0xff8a8a8a),
        error = Color(0xffff7a7a),
        errorContainer = Color(0xff3d1216),
        onErrorContainer = Color(0xffffa3a3),
    )

private val Onest =
    FontFamily(
        Font(R.font.onest_regular, FontWeight.Normal),
        Font(R.font.onest_medium, FontWeight.Medium),
        Font(R.font.onest_semibold, FontWeight.SemiBold),
    )

private fun type(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Onest, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

private val typography =
    Typography(
        displayLarge = type(40, 44, FontWeight.SemiBold),
        displayMedium = type(36, 40, FontWeight.SemiBold),
        displaySmall = type(32, 36, FontWeight.SemiBold),
        headlineLarge = type(32, 36, FontWeight.SemiBold),
        headlineMedium = type(28, 32, FontWeight.SemiBold),
        headlineSmall = type(26, 32, FontWeight.SemiBold),
        titleLarge = type(20, 26, FontWeight.SemiBold),
        titleMedium = type(17, 22, FontWeight.SemiBold),
        titleSmall = type(15, 20, FontWeight.Medium),
        bodyLarge = type(16, 22),
        bodyMedium = type(15, 20),
        bodySmall = type(14, 18),
        labelLarge = type(16, 20, FontWeight.Medium),
        labelMedium = type(14, 18),
        labelSmall = type(12, 16),
    )

private val shapes =
    Shapes(
        extraSmall = Tile,
        small = Tile,
        medium = Tile,
        large = RoundedCornerShape(16.dp),
        extraLarge = RoundedCornerShape(16.dp),
    )

/** Border of inputs. Row separators use the lighter outlineVariant. */
val line
    @Composable get() = if (isLight()) Color(0xffd4d4d4) else Color(0xff4a4a4a)

/** Fill of the main action, switches, charts and map pins. White text reads on it in both themes. */
val brand
    @Composable get() = if (isLight()) Color(0xff6418ff) else Color(0xff6f2bff)
val onBrand = Color.White

@Composable private fun isLight() = palette.surface.luminance() > .5f

val palette
    @Composable get() = MaterialTheme.colorScheme

@Composable
fun Theme(dark: Boolean, content: @Composable () -> Unit) =
    MaterialTheme(
        colorScheme = if (dark) night else day,
        typography = typography,
        shapes = shapes,
        content = content,
    )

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
    Text(t, style = MaterialTheme.typography.headlineSmall)

@Composable
fun Strong(t: String, modifier: Modifier = Modifier) =
    Text(
        t,
        modifier,
        style = MaterialTheme.typography.titleMedium,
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
    val scale by animateFloatAsState(if (down) .985f else 1f, Motion.press, label = "press")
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
        shape = Tile,
        interactionSource = source,
        colors =
            if (quiet) ButtonDefaults.buttonColors(palette.surfaceContainer, palette.onSurface)
            else ButtonDefaults.buttonColors(brand, onBrand),
    ) {
        Text(str(id), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun Pill(label: String, selected: Boolean = false, click: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val fill by
        animateColorAsState(
            if (selected) palette.onSurface else palette.surfaceContainer,
            tween(Motion.quick),
            label = "pill",
        )
    FilterChip(
        selected,
        click,
        { Text(label) },
        Modifier.heightIn(min = 48.dp).press(source),
        shape = Tile,
        border = null,
        colors =
            FilterChipDefaults.filterChipColors(
                containerColor = fill,
                selectedContainerColor = fill,
                selectedLabelColor = palette.surface,
                selectedLeadingIconColor = palette.surface,
            ),
        interactionSource = source,
    )
}

/** A flat row of a list, closed by a hairline. [inset] keeps text on the page margin. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    click: (() -> Unit)? = null,
    inset: Dp = 0.dp,
    rule: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth()
                .then(
                    if (click == null) Modifier
                    else Modifier.clickable(role = Role.Button, onClick = click)
                )
                .padding(horizontal = inset, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
        if (rule) HorizontalDivider(Modifier.padding(horizontal = inset))
    }
}

/** One line of the account menu. */
@Composable
fun MenuRow(id: Int, note: Int? = null, open: () -> Unit) =
    Column {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClick = open)
                .heightIn(min = 56.dp)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(str(id))
                note?.let { Hint(str(it)) }
            }
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                null,
                tint = palette.onSurfaceVariant,
            )
        }
        HorizontalDivider()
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
        shape = Tile,
        colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = line),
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
            .clip(Tile)
            .background(palette.surfaceVariant),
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
    Text(text, style = MaterialTheme.typography.titleLarge)

@Composable
fun Caption(text: String) =
    Text(text, style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)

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
    val on = if (isLight()) Color.White else Color(0xff3d3d3d)
    Row(
        Modifier.fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(palette.surfaceContainer, Tile)
            .padding(3.dp)
            .selectableGroup()
    ) {
        labels.forEachIndexed { i, label ->
            val fill by
                animateColorAsState(
                    if (active == i) on else on.copy(alpha = 0f),
                    tween(Motion.quick),
                    label = "segment",
                )
            Box(
                Modifier.weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(fill)
                    .selectable(active == i, role = Role.RadioButton) { choose(i) }
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (active == i) palette.onSurface else palette.onSurfaceVariant,
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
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
                labelColor = palette.onSurface,
            ),
        border = BorderStroke(1.dp, if (active) palette.onSurface else palette.outlineVariant),
    )
}
