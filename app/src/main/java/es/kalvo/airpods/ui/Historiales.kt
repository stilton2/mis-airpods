package es.kalvo.airpods.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.kalvo.airpods.Cambios
import es.kalvo.airpods.Db
import es.kalvo.airpods.Descarga
import es.kalvo.airpods.Estado
import es.kalvo.airpods.Historial
import es.kalvo.airpods.Lado
import es.kalvo.airpods.Lectura
import es.kalvo.airpods.R
import es.kalvo.airpods.Rato
import es.kalvo.airpods.Uso
import es.kalvo.airpods.Vigia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val ES = Locale.forLanguageTag("es-ES")
private val DIA_HORA = SimpleDateFormat("EEE d, HH:mm", ES)

/** Colores de las tres líneas: azul (izq., el primario de CAPod), amarillo (der.), verde (caja). Con leyenda: nunca color solo. */
@Composable private fun colorLado(l: Lado): Color = when (l) {
    Lado.IZQ -> MaterialTheme.colorScheme.primary
    Lado.DER -> MaterialTheme.colorScheme.secondary
    Lado.CAJA -> MaterialTheme.colorScheme.tertiary
}

private class DatosBateria(val lecturas: List<Lectura>, val descargas: Map<Lado, List<Descarga>>)

/** v1.2: gráfica de batería de los últimos días y cuánto dura cada carga (y si van a menos). */
@Composable
fun BateriaPantalla(alVolver: () -> Unit) {
    val ctx = LocalContext.current
    val version by Cambios.version.collectAsStateWithLifecycle()
    var dias by remember { mutableIntStateOf(3) }
    val ahora = remember(version) { System.currentTimeMillis() }
    val datos by produceState<DatosBateria?>(null, version) {
        value = withContext(Dispatchers.IO) {
            val todo = Db.get(ctx).lecturas(ahora - 60 * Db.DIA)
            DatosBateria(todo, Lado.entries.associateWith { Historial.descargas(todo, it) })
        }
    }

    Pantalla("Batería", alVolver) {
        val d = datos
        item {
            Hueco(4)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(1 to "Hoy", 3 to "3 días", 7 to "7 días").forEachIndexed { i, (n, t) ->
                    SegmentedButton(selected = dias == n, onClick = { dias = n }, shape = SegmentedButtonDefaults.itemShape(i, 3)) { Text(t) }
                }
            }
            Hueco()
        }
        item {
            val desde = ahora - dias * Db.DIA
            val l = d?.lecturas?.filter { it.t >= desde }.orEmpty()
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large) {
                Column(Modifier.padding(16.dp)) {
                    if (l.size < 2) Text(if (d == null) "Cargando…" else "Aún no hay lecturas de estos días. Se guardan mientras los AirPods están conectados.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else Grafica(l, desde, ahora)
                    Hueco(8)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { Lado.entries.forEach { Leyenda(it) } }
                }
            }
        }
        if (d != null) {
            grupo("Cuánto dura una carga", "dura") {
                listOf(Lado.IZQ, Lado.DER).forEach { lado ->
                    val m = Historial.media(d.descargas[lado].orEmpty())
                    val n = d.descargas[lado].orEmpty().size
                    fila { f -> FilaInfo(f, "${lado.texto}: " + (m?.let { "${Historial.horasTexto(it)} de música" } ?: "aún sin medir"),
                        if (n == 0) "Se mide al usarlos fuera de la caja un rato" else "Media de $n ${if (n == 1) "uso" else "usos"} · nuevos dan ${Historial.horasTexto(Historial.HORAS_FABRICA)}",
                        R.drawable.ic_reloj) }
                }
                val c = d.descargas[Lado.CAJA].orEmpty()
                val mc = Historial.media(c)
                fila { f -> FilaInfo(f, "Caja: " + (mc?.let { "${diasTexto(it / 24)} por carga" } ?: "aún sin medir"),
                    if (c.isEmpty()) "Se mide entre una carga y la siguiente" else "Media de ${c.size} ${if (c.size == 1) "carga" else "cargas"}",
                    R.drawable.ic_cargador) }
            }
            grupo("Desgaste", "desgaste") {
                listOf(Lado.IZQ, Lado.DER).forEach { lado ->
                    val l = d.descargas[lado].orEmpty()
                    val m = Historial.media(l)
                    val salud = m?.let { (it / Historial.HORAS_FABRICA * 100).roundToInt().coerceAtMost(100) }
                    fila { f -> FilaInfo(f, lado.texto + (salud?.let { ": dan un $it % de lo de nuevos" } ?: ""),
                        Historial.textoTendencia(Historial.tendencia(l, ahora)), R.drawable.ic_info) }
                }
            }
            val ultimas = d.descargas.values.flatten().sortedByDescending { it.fin }.take(10)
            grupo("Últimos usos", "usos") {
                if (ultimas.isEmpty()) fila { f -> FilaInfo(f, "Ninguno todavía", "Salen al usar los auriculares fuera de la caja") }
                ultimas.forEach { x ->
                    fila { f -> FilaInfo(f, "${x.lado.texto}: ${x.desde} → ${x.hasta} %",
                        DIA_HORA.format(Date(x.ini)) + " · " + (if (x.lado == Lado.CAJA) diasTexto(x.horas / 24) else Historial.horasTexto(x.horas))) }
                }
            }
            item { Nota("Las cuentas usan lo que la app ve con los AirPods conectados. Se guardan 60 días, solo en el móvil.") }
        }
    }
}

private fun diasTexto(d: Double): String = if (d < 1) "${(d * 24).roundToInt()} h" else "%.1f días".format(ES, d)

@Composable
private fun Leyenda(l: Lado) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(colorLado(l)))
        Spacer(Modifier.width(6.dp))
        Text(l.texto, style = MaterialTheme.typography.labelMedium)
    }
}

/** Líneas de batería (0–100 %) de los tres; se cortan donde no hay datos más de 30 min. */
@Composable
private fun Grafica(l: List<Lectura>, desde: Long, hasta: Long) {
    val rejilla = MaterialTheme.colorScheme.outlineVariant
    val etiqueta = MaterialTheme.colorScheme.onSurfaceVariant
    val colores = Lado.entries.associateWith { colorLado(it) }
    val ultima = l.last()
    val resumen = "Batería ahora: izquierdo ${ultima.izq} %, derecho ${ultima.der} %, caja ${ultima.caja} %"
    Column {
        Canvas(Modifier.fillMaxWidth().height(180.dp).semantics { contentDescription = resumen }) {
            val w = size.width; val h = size.height
            fun x(t: Long) = ((t - desde).toFloat() / (hasta - desde)).coerceIn(0f, 1f) * w
            fun y(pc: Int) = h - pc / 100f * h
            listOf(0, 50, 100).forEach { pc ->
                drawLine(rejilla, Offset(0f, y(pc)), Offset(w, y(pc)), strokeWidth = 1.dp.toPx())
            }
            Lado.entries.forEach { lado ->
                val path = Path(); var abierto = false; var ant: Lectura? = null
                l.forEach { r ->
                    val pc = when (lado) { Lado.IZQ -> r.izq; Lado.DER -> r.der; Lado.CAJA -> r.caja }
                    if (pc < 0) { abierto = false; return@forEach }
                    val corta = ant?.let { r.t - it.t > Historial.HUECO_AURICULAR } ?: true
                    if (!abierto || corta) { path.moveTo(x(r.t), y(pc)); abierto = true } else path.lineTo(x(r.t), y(pc))
                    ant = r
                }
                drawPath(path, colores.getValue(lado), style = Stroke(width = 2.5.dp.toPx()))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(DIA_HORA.format(Date(desde)), style = MaterialTheme.typography.labelSmall, color = etiqueta)
            Text("ahora", style = MaterialTheme.typography.labelSmall, color = etiqueta)
        }
    }
}

/** v1.2: horas al día con algún auricular puesto y aviso de muchas horas seguidas. */
@Composable
fun UsoPantalla(alVolver: () -> Unit) {
    val ctx = LocalContext.current
    val version by Cambios.version.collectAsStateWithLifecycle()
    val e = remember { Estado.get(ctx) }
    var aviso by remember { mutableStateOf(e.avisoUso) }
    var umbral by remember { mutableIntStateOf(e.umbralUsoMin) }
    var hoja by remember { mutableStateOf(false) }
    val zona = ZoneId.systemDefault()
    val ahora = remember(version) { System.currentTimeMillis() }
    val ratos by produceState(emptyList<Rato>(), version) {
        value = withContext(Dispatchers.IO) {
            val l = Db.get(ctx).usos(ahora - 8 * Db.DIA)
            if (e.usoDesde > 0) l + Rato(e.usoDesde, ahora) else l
        }
    }
    val dias = Uso.porDia(ratos, Uso.hoy(ahora, zona), 7, zona)
    val hoy = dias.last().second
    val media = dias.sumOf { it.second } / 7

    Pantalla("Tiempo de uso", alVolver) {
        item {
            Hueco(4)
            Text(Uso.texto(hoy) + " hoy", style = MaterialTheme.typography.displaySmall, modifier = Modifier.padding(start = 16.dp))
            Text(if (e.usoDesde > 0) "Puestos desde hace ${Uso.texto(ahora - e.usoDesde)}" else "Media de la semana: ${Uso.texto(media)} al día",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, top = 4.dp))
            Hueco()
        }
        item {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large) {
                Column(Modifier.padding(16.dp)) { Barras(dias) }
            }
        }
        grupo("Aviso", "aviso") {
            fila { f -> FilaInterruptor(f, "Avisar si llevo muchas horas seguidas", null, aviso) { aviso = it; e.avisoUso = it } }
            if (aviso) fila { f -> FilaEnlace(f, "Avisar después de", Uso.texto(umbral * 60_000L), R.drawable.ic_reloj) { hoja = true } }
        }
        item { Nota("Cuenta el tiempo con algún auricular en la oreja (lo dicen los AirPods). Quitártelos menos de 3 minutos no corta.") }
    }
    if (hoja) HojaElegir("Avisar después de", listOf(60, 90, 120, 180, 240).map { OpcionHoja(it.toString(), Uso.texto(it * 60_000L)) },
        umbral.toString(), { umbral = it.toInt(); e.umbralUsoMin = umbral; hoja = false; Vigia.refrescar(ctx) }, { hoja = false })
}

@Composable
private fun Barras(dias: List<Pair<java.time.LocalDate, Long>>) {
    val maximo = (dias.maxOf { it.second }).coerceAtLeast(60 * 60_000L)
    val color = MaterialTheme.colorScheme.primary
    val fondo = MaterialTheme.colorScheme.surfaceContainerHighest
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        dias.forEachIndexed { i, (dia, ms) ->
            val nombre = if (i == dias.size - 1) "hoy" else dia.dayOfWeek.getDisplayName(TextStyle.SHORT, ES).take(3)
            Column(horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.semantics { contentDescription = "$nombre: ${Uso.texto(ms)}" }) {
                Text(if (ms >= 60 * 60_000L) "%.1f".format(ES, ms / 3_600_000.0) else "${ms / 60_000}′",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Canvas(Modifier.width(22.dp).height(110.dp)) {
                    drawRoundRect(fondo, cornerRadius = CornerRadius(6.dp.toPx()))
                    val alto = size.height * (ms.toFloat() / maximo)
                    if (alto > 0) drawRoundRect(color, topLeft = Offset(0f, size.height - alto), size = Size(size.width, alto), cornerRadius = CornerRadius(6.dp.toPx()))
                }
                Text(nombre, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    Hueco(4)
    Text("Horas al día (′ = minutos)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
