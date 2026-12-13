package es.kalvo.airpods.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.kalvo.airpods.AapConexion
import es.kalvo.airpods.Apple
import es.kalvo.airpods.Cambios
import es.kalvo.airpods.Db
import es.kalvo.airpods.Estado
import es.kalvo.airpods.Estimacion
import es.kalvo.airpods.Pods
import es.kalvo.airpods.R
import es.kalvo.airpods.Sitio
import es.kalvo.airpods.haceTexto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Inicio v1.1 con el aspecto de CAPod (`main/ui/overview/cards/DualPodsCard.kt`, GPL-3.0): tarjeta
 * «Mis auriculares» con modelo y señal, dos aros de batería con el dibujo de cada auricular, etiquetas amarillas,
 * y la caja con su barra, «Cerrado/Abierto» y las cargas que quedan. Debajo, lo nuestro: dónde está la caja.
 */
@Composable
fun Inicio(alIr: (String) -> Unit) {
    val ctx = LocalContext.current
    val version by Cambios.version.collectAsStateWithLifecycle()
    val reanudar = rememberReanudar()
    var ahora by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(version) { ahora = System.currentTimeMillis() }
    LaunchedEffect(Unit) { while (true) { delay(30_000); ahora = System.currentTimeMillis() } }
    val ultimo by produceState<Pods?>(null, version, reanudar) { value = withContext(Dispatchers.IO) { Estado.get(ctx).ultimo } }
    val sitio by produceState<Sitio?>(null, version) {
        value = withContext(Dispatchers.IO) { Db.get(ctx).sitios().firstOrNull { it.tipo.esCaja } }
    }
    val enVehiculo = remember(version) { Estado.get(ctx).cajaEnVehiculo }
    val falta = Permisos.faltaEsencial(ctx)

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Text("Mis AirPods", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp))
            if (falta) {
                Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Bloque(Tono.AVISO, "Faltan permisos. Sin ellos no puedo leer tus AirPods.")
                    BotonPrincipal("Dar permisos", R.drawable.ic_ok) { alIr(Destinos.PERMISOS) }
                }
            }
            TarjetaAuriculares(ultimo, ahora)
            if (enVehiculo) Bloque(Tono.AVISO, "La caja va en el vehículo", Modifier.padding(8.dp))
            TarjetaCaja(sitio, ahora, alIr)
        }
        Column(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)).padding(bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { BotonTexto("Detalles") { alIr(Destinos.DETALLES) } }
    }
}

/** Dato «en vivo»: conexión AAP lista o un dato de hace menos de un minuto. */
private fun enVivo(p: Pods?, ahora: Long) = AapConexion.estado == "Listo" || (p != null && ahora - p.t < 60_000)

/** Calidad de señal 0..1 (CAPod rssiQuality): por la señal del anuncio si es reciente; con AAP lista, llena. */
private fun calidad(p: Pods?, ahora: Long): Float? {
    if (p != null && p.fuente == "BLE" && ahora - p.t < 30_000 && p.rssi < 0) return ((p.rssi + 100) / 60f).coerceIn(0f, 1f)
    if (AapConexion.estado == "Listo") return 1f
    return if (p != null && ahora - p.t < 60_000) 0.5f else null
}

@Composable
private fun TarjetaAuriculares(p: Pods?, ahora: Long) {
    val vivo = enVivo(p, ahora)
    Tarjeta {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Image(painterResource(R.drawable.capod_airpods_both), contentDescription = null, modifier = Modifier.size(44.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Mis auriculares", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Senal(calidad(p, ahora), Modifier.padding(start = 6.dp))
                }
                val estado = when {
                    AapConexion.estado == "Listo" -> "Conectados"
                    p == null -> "Aún sin datos"
                    vivo -> "Cerca"
                    else -> haceTexto(ahora - p.t).replaceFirstChar { it.uppercase() }
                }
                Text("${Apple.nombreModelo(p?.modelo ?: 0)} · $estado", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(16.dp))
        Surface(
            modifier = Modifier.fillMaxWidth().then(if (!vivo) Modifier.alpha(0.7f) else Modifier),
            shape = RoundedCornerShape(12.dp), tonalElevation = 4.dp,
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Aro("Izquierdo", R.drawable.capod_airpods_left, p?.izq ?: -1, p?.izqCarga == true, p?.izqEnCaja, p?.izqEnOreja == true,
                        p?.mic == 1, Modifier.weight(1f))
                    Aro("Derecho", R.drawable.capod_airpods_right, p?.der ?: -1, p?.derCarga == true, p?.derEnCaja, p?.derEnOreja == true,
                        p?.mic == 2, Modifier.weight(1f))
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                FilaCaja(p)
            }
        }
        if (p != null && !vivo) {
            Spacer(Modifier.height(8.dp))
            Text("Último dato: ${haceTexto(ahora - p.t)} · con la caja cerrada no emiten", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.End))
        }
        if (p == null) {
            Spacer(Modifier.height(8.dp))
            Text("Abre la tapa de la caja cerca del móvil", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

@Composable
private fun Tarjeta(contenido: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth().padding(8.dp), shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
    ) { Column(Modifier.padding(16.dp).animateContentSize(), content = contenido) }
}

/** Aro de batería con el dibujo del auricular dentro (CAPod PodGauge). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Aro(nombre: String, dibujo: Int, pc: Int, carga: Boolean, enCaja: Boolean?, enOreja: Boolean, mic: Boolean, modifier: Modifier) {
    val progreso by animateFloatAsState(if (pc < 0) 0f else pc / 100f, tween(600, easing = FastOutSlowInEasing), label = "aro")
    Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(68.dp)) {
            CircularProgressIndicator(progress = { 1f }, modifier = Modifier.size(68.dp), color = MaterialTheme.colorScheme.surfaceVariant,
                strokeWidth = 6.dp, trackColor = MaterialTheme.colorScheme.surfaceVariant, strokeCap = StrokeCap.Round)
            if (pc >= 0) CircularProgressIndicator(progress = { progreso }, modifier = Modifier.size(68.dp), color = colorPila(pc),
                strokeWidth = 6.dp, trackColor = MaterialTheme.colorScheme.surfaceVariant, strokeCap = StrokeCap.Round)
            Image(painterResource(dibujo), contentDescription = nombre, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (pc < 0) "?" else "$pc %", style = MaterialTheme.typography.titleMedium,
                color = if (pc < 0) MaterialTheme.colorScheme.onSurfaceVariant else colorTextoPila(pc), modifier = Modifier.alignByBaseline())
            val resto = if (!carga && enCaja == false) Estimacion.minutosRestantes(pc) else null
            if (resto != null) Text("· ${Estimacion.duracion(resto)}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.alignByBaseline())
        }
        Spacer(Modifier.height(4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (carga) Etiqueta(R.drawable.ic_rayo, "Cargando" + (Estimacion.minutosHastaLleno(pc)?.let { " · ${Estimacion.duracion(it)}" } ?: ""))
            else if (enCaja == true) Etiqueta(R.drawable.ic_rejilla, "En la caja")
            if (mic) Etiqueta(R.drawable.ic_mic, "Micrófono")
            if (enOreja) Etiqueta(R.drawable.ic_oreja, "Puesto")
            else if (enCaja == false) Etiqueta(R.drawable.ic_aviso, "Fuera")
        }
    }
}

/** Etiqueta amarilla (CAPod StatusChip: secondaryContainer). */
@Composable
private fun Etiqueta(icono: Int, texto: String) {
    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icono), contentDescription = null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.width(3.dp))
            Text(texto, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

/** La caja: dibujo, %, barra, etiquetas y las cargas que quedan (CAPod CaseRow + CaseChargesLine). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilaCaja(p: Pods?) {
    val pc = p?.caja ?: -1
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Image(painterResource(R.drawable.capod_airpods_case), contentDescription = "Caja", modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (pc < 0) "?" else "$pc %", style = MaterialTheme.typography.bodyMedium,
                color = if (pc < 0) MaterialTheme.colorScheme.onSurfaceVariant else colorTextoPila(pc), modifier = Modifier.padding(end = 8.dp))
            Capsula(pc, Modifier.weight(1f).height(8.dp))
            Spacer(Modifier.width(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (p?.cajaCarga == true) Etiqueta(R.drawable.ic_rayo, "Cargando")
                if (p != null && p.tapaSabida) Etiqueta(R.drawable.ic_rejilla, if (p.tapaAbierta) "Abierto" else "Cerrado")
            }
        }
        Estimacion.cargasCaja(pc)?.let { t ->
            val suficiente = pc > 0 && Estimacion.cargasCaja(pc)!!.startsWith("Al menos")
            Text(t, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                color = if (suficiente) (if (isSystemInDarkTheme()) Color(0xFFA5D6A7) else Color(0xFF003B0C)) else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Capsula(pc: Int, modifier: Modifier) {
    val forma = RoundedCornerShape(6.dp)
    val f by animateFloatAsState(if (pc < 0) 0f else pc / 100f, tween(600, easing = FastOutSlowInEasing), label = "capsula")
    Box(modifier.clip(forma).background(MaterialTheme.colorScheme.surfaceVariant)) {
        if (pc >= 0) Box(Modifier.fillMaxHeight().fillMaxWidth(f).clip(forma).background(colorPila(pc)))
    }
}

/** Barras de señal (CAPod SignalIndicator). null = sin señal. */
@Composable
private fun Senal(q: Float?, modifier: Modifier) {
    val barras = when { q == null -> 0; q >= 0.8f -> 4; q >= 0.6f -> 3; q >= 0.4f -> 2; q >= 0.2f -> 1; else -> 0 }
    val tinte = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier.size(12.dp).semantics { contentDescription = if (q == null) "Sin señal" else "Señal: $barras de 4" }) {
        val hueco = size.width * 0.12f
        val ancho = (size.width - hueco * 3) / 4
        for (i in 0 until 4) {
            val alto = size.height * (i + 1) / 4f
            drawRoundRect(if (i < barras) tinte else tinte.copy(alpha = 0.3f), Offset(i * (ancho + hueco), size.height - alto),
                Size(ancho, alto), CornerRadius(ancho * 0.4f, ancho * 0.4f))
        }
    }
}

/** Lo nuestro: dónde está la caja, con mapa pequeño y «Cómo llegar». */
@Composable
private fun TarjetaCaja(s: Sitio?, ahora: Long, alIr: (String) -> Unit) {
    val ctx = LocalContext.current
    Tarjeta {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { alIr(Destinos.MAPA) }) {
            Icon(painterResource(R.drawable.ic_mapa), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s?.tipo?.texto ?: "Dónde está la caja", style = MaterialTheme.typography.titleMedium)
                Text(s?.let { haceTexto(ahora - it.t).replaceFirstChar { c -> c.uppercase() } + " · ±${it.precision.toInt()} m" }
                    ?: "Se apunta al sacar o guardar los auriculares", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(painterResource(R.drawable.ic_derecha), contentDescription = "Ver la semana", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (s != null) {
            Spacer(Modifier.height(12.dp))
            MapaPequeno(s, Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(12.dp)))
            Spacer(Modifier.height(12.dp))
            BotonPrincipal("Cómo llegar", R.drawable.ic_mapa) { comoLlegar(ctx, s) }
        }
    }
}
