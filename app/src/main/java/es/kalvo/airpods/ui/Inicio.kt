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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.drawscope.Stroke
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
import es.kalvo.airpods.Dibujos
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
 * Inicio v1.4, diseño propio (antes copiaba el aspecto de CAPod): arriba el dibujo de tus AirPods con su modelo y si están
 * cerca; debajo una tarjeta con tres aros de batería (izquierdo, derecho y caja, como el widget de baterías del iPhone)
 * y, en otra tarjeta, dónde está la caja con su mapa pequeño y «Cómo llegar».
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
    val modeloSabido by produceState(-1, version, reanudar) { value = withContext(Dispatchers.IO) { Estado.get(ctx).modeloBle } }
    val sitio by produceState<Sitio?>(null, version) {
        value = withContext(Dispatchers.IO) { Db.get(ctx).sitios().firstOrNull { it.tipo.esCaja } }
    }
    val enVehiculo = remember(version) { Estado.get(ctx).cajaEnVehiculo }
    val falta = Permisos.faltaEsencial(ctx)
    val modelo = if (modeloSabido > 0) modeloSabido else ultimo?.modelo ?: 0

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Cabeza(modelo, modeloSabido == 0, ultimo, ahora)
            if (falta) {
                Bloque(Tono.AVISO, "Faltan permisos. Sin ellos no puedo leer tus AirPods.")
                BotonPrincipal("Dar permisos", R.drawable.ic_ok) { alIr(Destinos.PERMISOS) }
            }
            TarjetaBateria(modelo, ultimo, ahora)
            if (enVehiculo) Bloque(Tono.AVISO, "La caja va en el vehículo")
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

/** Calidad de señal 0..1: por la señal del anuncio si es reciente; con AAP lista, llena. */
private fun calidad(p: Pods?, ahora: Long): Float? {
    if (p != null && p.fuente == "BLE" && ahora - p.t < 30_000 && p.rssi < 0) return ((p.rssi + 100) / 60f).coerceIn(0f, 1f)
    if (AapConexion.estado == "Listo") return 1f
    return if (p != null && ahora - p.t < 60_000) 0.5f else null
}

/** Arriba: el dibujo de tus AirPods, su modelo y si están cerca. */
@Composable
private fun Cabeza(modelo: Int, sinConfirmar: Boolean, p: Pods?, ahora: Long) {
    val dib = Dibujos.de(modelo)
    val cascos = Apple.modelo(modelo)?.doble == false
    Column(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.Bottom) {
            if (cascos) Image(painterResource(dib.izq), contentDescription = null, modifier = Modifier.size(104.dp))
            else {
                // Los dos auriculares un poco montados, como se ven en la caja.
                Image(painterResource(dib.izq), contentDescription = null, modifier = Modifier.size(88.dp).offset(x = 7.dp))
                Image(painterResource(dib.der), contentDescription = null, modifier = Modifier.size(88.dp).offset(x = (-7).dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(if (modelo == 0) "Tus AirPods" else Apple.nombreModelo(modelo), style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center)
        Row(verticalAlignment = Alignment.CenterVertically) {
            val estado = when {
                AapConexion.estado == "Listo" -> "Conectados"
                p == null -> "Aún sin datos"
                enVivo(p, ahora) -> "Cerca"
                else -> "Vistos " + haceTexto(ahora - p.t)
            }
            Text(estado + if (sinConfirmar && p != null) " · modelo sin confirmar" else "", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Senal(calidad(p, ahora), Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun Tarjeta(contenido: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp).animateContentSize(), content = contenido)
    }
}

/** Los aros de batería: izquierdo, derecho y caja (o uno solo en cascos). */
@Composable
private fun TarjetaBateria(modelo: Int, p: Pods?, ahora: Long) {
    val vivo = enVivo(p, ahora)
    val dib = Dibujos.de(modelo)
    val m = p?.modelo ?: modelo
    Tarjeta {
        Row(Modifier.fillMaxWidth().then(if (p != null && !vivo) Modifier.alpha(0.75f) else Modifier), horizontalArrangement = Arrangement.SpaceEvenly) {
            if (p?.unico == true || Apple.modelo(modelo)?.doble == false) {
                Aro("Batería", dib.izq, p?.izq ?: -1, p?.izqCarga == true, estadoPod(p?.izq ?: -1, p?.izqCarga == true, false, p?.izqEnOreja == true, false, m),
                    Modifier.weight(1f))
            } else {
                Aro("Izquierdo", dib.izq, p?.izq ?: -1, p?.izqCarga == true,
                    p?.let { estadoPod(it.izq, it.izqCarga, it.izqEnCaja, it.izqEnOreja, it.mic == 1, m) }, Modifier.weight(1f))
                Aro("Derecho", dib.der, p?.der ?: -1, p?.derCarga == true,
                    p?.let { estadoPod(it.der, it.derCarga, it.derEnCaja, it.derEnOreja, it.mic == 2, m) }, Modifier.weight(1f))
                if (dib.caja != null) Aro("Caja", dib.caja, p?.caja ?: -1, p?.cajaCarga == true, p?.let { estadoCaja(it) }, Modifier.weight(1f))
            }
        }
        val pc = p?.caja ?: -1
        if (p != null && !p.unico) Estimacion.cargasCaja(pc, m)?.let { t ->
            Spacer(Modifier.height(12.dp))
            Text(t, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (p != null && !vivo) {
            Spacer(Modifier.height(8.dp))
            Text("Último dato ${haceTexto(ahora - p.t)}. Con la caja cerrada no emiten.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        if (p == null) {
            Spacer(Modifier.height(12.dp))
            Text("Abre la caja junto al móvil", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** Una línea corta bajo el % de un auricular: «Puesto · 3h 10m», «En la caja», «Cargando · 8m». */
private fun estadoPod(pc: Int, carga: Boolean, enCaja: Boolean, enOreja: Boolean, mic: Boolean, modelo: Int): String {
    val resto = Estimacion.minutosRestantes(pc, modelo)?.let { Estimacion.duracion(it) }
    return when {
        carga -> "Cargando" + (Estimacion.minutosHastaLleno(pc, modelo)?.let { " · ${Estimacion.duracion(it)}" } ?: "")
        enCaja -> "En la caja"
        enOreja -> "Puesto" + (if (mic) " · micro" else "") + (resto?.let { " · $it" } ?: "")
        else -> "Fuera" + (resto?.let { " · $it" } ?: "")
    }
}

private fun estadoCaja(p: Pods): String? = when {
    p.cajaCarga -> "Cargando"
    p.tapaSabida -> if (p.tapaAbierta) "Abierta" else "Cerrada"
    else -> null
}

/** Aro de batería propio: pista gris, arco de color según el nivel, el dibujo dentro y una marca de rayo si carga. */
@Composable
private fun Aro(nombre: String, dibujo: Int, pc: Int, carga: Boolean, estado: String?, modifier: Modifier) {
    val progreso by animateFloatAsState(if (pc < 0) 0f else pc / 100f, tween(700, easing = FastOutSlowInEasing), label = "aro")
    val pista = MaterialTheme.colorScheme.surfaceContainerHighest
    val color = colorPila(pc)
    val desc = "$nombre: " + (if (pc < 0) "sin dato" else "$pc %") + (estado?.let { ", $it" } ?: "")
    Column(modifier.semantics(mergeDescendants = true) { contentDescription = desc }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(84.dp)) {
            Canvas(Modifier.size(84.dp)) {
                val grueso = 7.dp.toPx()
                val lado = size.minDimension - grueso
                val esquina = Offset(grueso / 2, grueso / 2)
                drawArc(pista, 0f, 360f, false, esquina, Size(lado, lado), style = Stroke(grueso))
                if (pc >= 0 && progreso > 0f) drawArc(color, -90f, 360f * progreso, false, esquina, Size(lado, lado),
                    style = Stroke(grueso, cap = StrokeCap.Round))
            }
            Image(painterResource(dibujo), contentDescription = null, modifier = Modifier.size(46.dp))
            if (carga) Surface(shape = CircleShape, color = colores(Tono.OK).fuerte, modifier = Modifier.align(Alignment.BottomEnd).size(24.dp)) {
                Icon(painterResource(R.drawable.ic_rayo), contentDescription = null, tint = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.padding(4.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(if (pc < 0) "–" else "$pc %", style = MaterialTheme.typography.titleLarge,
            color = if (pc < 0) MaterialTheme.colorScheme.onSurfaceVariant else colorTextoPila(pc))
        Text(nombre, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (estado != null) Text(estado, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(top = 2.dp, start = 2.dp, end = 2.dp))
    }
}

/** Barras de señal (4 barras). null = sin señal. */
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
                Text(s?.let { haceTexto(ahora - it.t).replaceFirstChar { c -> c.uppercase() } + if (it.precision > 0f) " · ±${it.precision.toInt()} m" else "" }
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
