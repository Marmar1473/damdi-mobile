@file:Suppress("DEPRECATION")

package kz.damdi.customer

import android.animation.ValueAnimator
import android.graphics.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import kz.damdi.customer.core.Point
import android.view.MotionEvent
import androidx.compose.ui.graphics.luminance
import org.maplibre.android.annotations.*
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.*
import org.maplibre.android.maps.*

private fun Point.coord() = LatLng(lat, lng)

private fun icon(view: MapView, color: Int, foreground: Int, label: String): Icon {
    val density = view.resources.displayMetrics.density
    val size = (36 * density).toInt()
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val mid = size / 2f
    p.color = foreground
    c.drawCircle(mid, mid, mid, p)
    p.color = color
    c.drawCircle(mid, mid, mid - 2 * density, p)
    p.color = foreground
    p.textSize = 16 * density
    p.textAlign = Paint.Align.CENTER
    p.isFakeBoldText = true
    c.drawText(label, mid, mid - (p.ascent() + p.descent()) / 2, p)
    return IconFactory.getInstance(view.context).fromBitmap(bmp)
}

@Composable
fun DeliveryMap(pickup: Point, drop: Point, live: Live? = null, select: ((Point) -> Unit)? = null) {
    val context = LocalContext.current
    val style = if (palette.background.luminance() < .5f) BuildConfig.DARK else BuildConfig.LIGHT
    val view = remember(style) {
        object : MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)) {
            override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                // Keep the surrounding checkout or order scroll from stealing a pan or pinch.
                if (event.actionMasked == MotionEvent.ACTION_DOWN)
                    parent?.requestDisallowInterceptTouchEvent(true)
                val handled = super.dispatchTouchEvent(event)
                if (!handled || event.actionMasked == MotionEvent.ACTION_UP ||
                    event.actionMasked == MotionEvent.ACTION_CANCEL)
                    parent?.requestDisallowInterceptTouchEvent(false)
                return handled
            }
        }.apply {
            onCreate(null)
        }
    }
    val owner = LocalLifecycleOwner.current
    var map by remember(view) { mutableStateOf<MapLibreMap?>(null) }
    val callback by rememberUpdatedState(select)
    var exploring by remember(view) { mutableStateOf(false) }
    DisposableEffect(view, owner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        view.getMapAsync { m ->
            m.setStyle(Style.Builder().fromUri(style)) { map = m }
            m.addOnCameraMoveStartedListener { if (it == 1) exploring = true }
            m.addOnMapClickListener { p ->
                callback?.invoke(Point(p.latitude, p.longitude))
                callback != null
            }
        }
        onDispose {
            owner.lifecycle.removeObserver(observer)
            view.onPause()
            view.onStop()
            view.onDestroy()
        }
    }
    key(view) { AndroidView({ view }, Modifier.fillMaxWidth().height(280.dp).clip(Tile)) }
    Hint(BuildConfig.CREDIT)
    val m = map ?: return
    val courier = live?.tracking?.courierLocation
    var previous by remember { mutableStateOf<Point?>(null) }
    val ink = palette.onSurface.toArgb()
    val accent = palette.primary.toArgb()
    val foreground = palette.surface.toArgb()
    val fill = brand.toArgb()
    val onFill = onBrand.toArgb()
    DisposableEffect(m, pickup, drop, live, ink, accent, fill, foreground) {
        m.clear()
        fun mark(p: Point, c: Int, s: String, on: Int = foreground) =
            m.addMarker(MarkerOptions().position(p.coord()).icon(icon(view, c, on, s)))
        mark(pickup, ink, "A")
        mark(drop, fill, "B", onFill)
        live?.roads?.forEach { road ->
            val coords =
                road.coordinates.mapNotNull { if (it.size >= 2) LatLng(it[1], it[0]) else null }
            if (coords.size > 1)
                m.addPolyline(PolylineOptions().addAll(coords).color(accent).width(5f))
        }
        val anim =
            courier?.let { to ->
                val from = previous ?: to
                val marker = mark(from, ink, "➤")
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = Motion.travel.toLong()
                    addUpdateListener {
                        val t = it.animatedFraction
                        previous =
                            Point(
                                from.lat + (to.lat - from.lat) * t,
                                from.lng + (to.lng - from.lng) * t,
                            )
                        marker.position = previous!!.coord()
                    }
                    start()
                }
            }
        onDispose { anim?.cancel() }
    }
    LaunchedEffect(m, drop, pickup, courier) {
        if (select != null) exploring = false
        if (exploring) return@LaunchedEffect
        val points = listOfNotNull(pickup, drop, courier).distinct()
        val update =
            if (points.size == 1) CameraUpdateFactory.newLatLngZoom(drop.coord(), 14.0)
            else
                CameraUpdateFactory.newLatLngBounds(
                    LatLngBounds.Builder().includes(points.map { it.coord() }).build(),
                    96,
                )
        if (ValueAnimator.areAnimatorsEnabled()) m.easeCamera(update, Motion.glide)
        else m.moveCamera(update)
    }
}
