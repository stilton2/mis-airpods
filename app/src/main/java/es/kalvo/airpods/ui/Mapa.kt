package es.kalvo.airpods.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import es.kalvo.airpods.Db
import es.kalvo.airpods.R
import es.kalvo.airpods.Sitio
import es.kalvo.airpods.haceTexto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

/** Abre Google Maps con la ruta andando al sitio; si no esta instalado, cualquier app de mapas. */
fun comoLlegar(ctx: Context, s: Sitio) {
    val nav = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${s.lat},${s.lon}&mode=w")).setPackage("com.google.android.apps.maps")
    val geo = Intent(Intent.ACTION_VIEW, Uri.parse("geo:${s.lat},${s.lon}?q=${s.lat},${s.lon}"))
    runCatching { ctx.startActivity(nav) }.recoverCatching { ctx.startActivity(geo) }
}

@Composable
fun MapaPantalla(alVolver: () -> Unit) {
    val ctx = LocalContext.current
    val sitios by produceState(emptyList<Sitio>()) { value = withContext(Dispatchers.IO) { Db.get(ctx).sitios() } }
    var elegido by remember { mutableStateOf<Sitio?>(null) }
    val objetivo = elegido ?: sitios.firstOrNull { it.tipo.esCaja } ?: sitios.firstOrNull()

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(title = { Text("Dónde estuvo la caja") }, navigationIcon = {
                IconButton(onClick = alVolver) { Icon(painterResource(R.drawable.ic_atras), "Volver") }
            })
        },
        bottomBar = {
            if (objetivo != null) BarraAbajo { BotonPrincipal("Cómo llegar", R.drawable.ic_mapa) { comoLlegar(ctx, objetivo) } }
        },
    ) { dentro ->
        Column(Modifier.fillMaxSize().padding(dentro)) {
            Mapa(sitios, objetivo, Modifier.fillMaxWidth().weight(1f)) { elegido = it }
            if (sitios.isEmpty()) {
                Text("Aún no hay sitios esta semana. Aparecerán al sacar o guardar los auriculares.",
                    modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(Modifier.fillMaxWidth().height(180.dp)) {
                    items(sitios, key = { it.id }) { s ->
                        ListItem(
                            headlineContent = { Text(s.tipo.texto) },
                            supportingContent = { Text(haceTexto(System.currentTimeMillis() - s.t)) },
                            colors = ListItemDefaults.colors(containerColor = if (s.id == objetivo?.id) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface),
                            modifier = Modifier.clickable { elegido = s },
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

/** Mapa pequeño de Inicio (v1.1): solo enseña el sitio, sin tocar (al pulsar la tarjeta se abre el mapa grande). */
@Composable
fun MapaPequeno(sitio: Sitio, modifier: Modifier) = Mapa(listOf(sitio), sitio, modifier, interactivo = false) {}

@Composable
private fun Mapa(sitios: List<Sitio>, objetivo: Sitio?, modifier: Modifier, interactivo: Boolean = true, alElegir: (Sitio) -> Unit) {
    val ctx = LocalContext.current
    val dueno = LocalLifecycleOwner.current
    val vista = remember {
        // Mosaicos y cache en la carpeta privada de la app; el user agent es el nombre del paquete (sin datos personales).
        Configuration.getInstance().apply {
            userAgentValue = ctx.packageName
            osmdroidBasePath = ctx.cacheDir.resolve("osmdroid"); osmdroidTileCache = ctx.cacheDir.resolve("osmdroid/tiles")
        }
        MapView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setTileSource(TileSourceFactory.MAPNIK); setMultiTouchControls(interactivo)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(if (interactivo) 16.0 else 17.0)
            if (!interactivo) { setOnTouchListener { _, _ -> true }; isClickable = false }
        }
    }
    DisposableEffect(dueno) {
        val o = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) vista.onResume() else if (e == Lifecycle.Event.ON_PAUSE) vista.onPause()
        }
        dueno.lifecycle.addObserver(o)
        onDispose { dueno.lifecycle.removeObserver(o); vista.onDetach() }
    }
    AndroidView(modifier = modifier, factory = { vista }, update = { m ->
        m.overlays.clear()
        sitios.forEach { s ->
            m.overlays.add(Marker(m).apply {
                position = GeoPoint(s.lat, s.lon)
                title = s.tipo.texto; subDescription = haceTexto(System.currentTimeMillis() - s.t)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                setOnMarkerClickListener { mk, mv -> mk.showInfoWindow(); mv.controller.animateTo(mk.position); alElegir(s); true }
                if (s.id == objetivo?.id && interactivo) showInfoWindow()
            })
        }
        objetivo?.let { if (interactivo) m.controller.animateTo(GeoPoint(it.lat, it.lon)) else m.controller.setCenter(GeoPoint(it.lat, it.lon)) }
        m.invalidate()
    })
}
