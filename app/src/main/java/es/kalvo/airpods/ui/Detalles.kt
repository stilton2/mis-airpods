package es.kalvo.airpods.ui

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import es.kalvo.airpods.BuildConfig
import es.kalvo.airpods.Db
import es.kalvo.airpods.Estado
import es.kalvo.airpods.R
import es.kalvo.airpods.Aap
import es.kalvo.airpods.Llamadas
import es.kalvo.airpods.Vigia
import es.kalvo.airpods.Apple
import es.kalvo.airpods.Cambios
import es.kalvo.airpods.Motor
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun Detalles(alVolver: () -> Unit, alIr: (String) -> Unit) {
    val ctx = LocalContext.current
    val e = remember { Estado.get(ctx) }
    var ventanita by remember { mutableStateOf(e.ventanita) }
    var bateria by remember { mutableStateOf(e.avisosBateria) }
    var coche by remember { mutableStateOf(e.avisoCoche) }
    var borrar by remember { mutableStateOf(false) }
    var notif by remember { mutableStateOf(e.notifBateria) }
    var elegirModelo by remember { mutableStateOf(false) }
    val version by Cambios.version.collectAsStateWithLifecycle()
    val modelo = remember(version) { e.modeloBle }
    var olvido by remember { mutableStateOf(e.avisoOlvido) }
    var llama by remember { mutableStateOf(e.quienLlama && Llamadas.tienePermisos(ctx)) }
    val falta = Permisos.faltaEsencial(ctx)
    // «Decir quién llama»: los permisos se piden solo al encenderlo.
    val pedirLlamadas = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val ok = Llamadas.tienePermisos(ctx)
        llama = ok; e.quienLlama = ok; Vigia.refrescar(ctx)
        if (!ok) Toast.makeText(ctx, "Sin esos permisos no puedo decir quién llama", Toast.LENGTH_LONG).show()
    }
    val dt = Aap.Toque.de(e.dtIzq)?.let { i -> Aap.Toque.de(e.dtDer)?.let { d -> if (i == d) i.texto else "${i.texto} / ${d.texto}" } }
        ?: if (es.kalvo.airpods.AapConexion.sinSoporte(ctx)) "No se puede leer en este móvil" else null

    Pantalla("Detalles", alVolver) {
        grupo("Mis AirPods", "mios") {
            fila { f -> FilaEnlace(f, "Tus AirPods",
                if (modelo == 0) "Aún sin saber · abre la caja junto al móvil" else "${Apple.nombreModelo(modelo)} · cambiar",
                R.drawable.ic_airpods) { elegirModelo = true } }
            fila { f -> FilaEnlace(f, "Doble toque", (dt ?: "Ver y cambiar") + if (e.asistente) " · asistente sin música" else "", R.drawable.ic_oreja) { alIr(Destinos.DOBLE_TOQUE) } }
            fila { f -> FilaEnlace(f, "Nombre", e.nombre.ifEmpty { "Cambiar el nombre" }, R.drawable.ic_airpods) { alIr(Destinos.NOMBRE) } }
            fila { f -> FilaEnlace(f, "Probar micrófono", "Graba unos segundos y dice qué auricular", R.drawable.ic_mic) { alIr(Destinos.MICRO) } }
        }
        grupo("Historial", "historial") {
            fila { f -> FilaEnlace(f, "Batería de estos días", "Gráfica, cuánto dura cada carga y desgaste", R.drawable.ic_cargador) { alIr(Destinos.BATERIA) } }
            fila { f -> FilaEnlace(f, "Tiempo de uso", "Horas al día con los auriculares puestos", R.drawable.ic_reloj) { alIr(Destinos.USO) } }
        }
        grupo("Avisos", "avisos") {
            fila { f -> FilaInterruptor(f, "Notificación con la batería",
                if (notif) "Fija mientras están conectados" else "Apagada: queda un aviso mínimo sin batería, que Android exige. La app sigue igual.",
                notif) { notif = it; e.notifBateria = it; Vigia.cambiarNotificacion(ctx) } }
            if (!notif) fila { f -> FilaEnlace(f, "Quitar también ese aviso", "En los ajustes del móvil, apaga «Servicio en marcha»", R.drawable.ic_notif) {
                Vigia.aviso(ctx, null) // crea el canal si aún no existe
                runCatching {
                    ctx.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, Vigia.CANAL_OCULTO))
                }
            } }
            fila { f -> FilaInterruptor(f, "Ventanita al conectar o abrir la caja", "Batería de la caja y de los auriculares", ventanita) { ventanita = it; e.ventanita = it } }
            fila { f -> FilaInterruptor(f, "Batería baja", "Caja o auricular por debajo del 20 %", bateria) { bateria = it; e.avisosBateria = it } }
            fila { f -> FilaInterruptor(f, "La caja se quedó en el coche", "Al bajar andando con un auricular puesto", coche) { coche = it; e.avisoCoche = it } }
            fila { f -> FilaInterruptor(f, "Te dejas la caja", "Si te alejas más de 100 m con un auricular puesto", olvido) { olvido = it; e.avisoOlvido = it; Vigia.refrescar(ctx) } }
            fila { f -> FilaInterruptor(f, "Decir quién llama", "Por el auricular puesto, al sonar una llamada", llama) {
                if (it && !Llamadas.tienePermisos(ctx)) pedirLlamadas.launch(Llamadas.PERMISOS.toTypedArray())
                else { llama = it; e.quienLlama = it; Vigia.refrescar(ctx) }
            } }
        }
        grupo("Ajustes", "ajustes") {
            fila { f -> FilaEnlace(f, "Permisos", if (falta) "Falta alguno" else "Todo concedido", R.drawable.ic_ok,
                if (falta) Tono.AVISO else Tono.OK) { alIr(Destinos.PERMISOS) } }
            fila { f -> FilaEnlace(f, "Mapa de la semana", "Dónde estuvo la caja", R.drawable.ic_mapa) { alIr(Destinos.MAPA) } }
            fila { f -> FilaEnlace(f, "Diagnóstico", "Conexión directa: ${if (es.kalvo.airpods.AapConexion.sinSoporte(ctx) && es.kalvo.airpods.AapConexion.estado != "Listo") "no disponible en este móvil" else es.kalvo.airpods.AapConexion.estado.lowercase()} · anuncios y registro", R.drawable.ic_lista) { alIr(Destinos.DIAG) } }
        }
        grupo("Datos", "datos") {
            fila { f -> FilaEnlace(f, "Borrar el historial de sitios", "Solo está en este móvil", R.drawable.ic_cerrar) { borrar = true } }
            fila { f -> FilaInfo(f, "Versión", BuildConfig.VERSION_NAME, R.drawable.ic_info) }
        }
        item { Nota("Los sitios se guardan solo en el móvil y se borran a la semana. El mapa baja mosaicos de OpenStreetMap: es lo único que sale a internet.") }
        item { Nota("La lectura de los AirPods se basa en CAPod (d4rken, código abierto GPL-3.0). Diseño y dibujos propios. Esta app también es GPL-3.0.") }
    }
    if (elegirModelo) HojaElegir(
        "Tus AirPods",
        listOf(OpcionHoja("0", "Detectar solos", "Con los AirPods conectados, abre la caja junto al móvil")) +
            Apple.MODELOS.map { OpcionHoja(it.codigo.toString(), it.nombre) },
        modelo.toString(),
        alElegir = { id -> elegirModelo = false; val c = id.toInt(); Thread { Motor.elegirModelo(ctx, c) }.start() },
        alCerrar = { elegirModelo = false },
    )
    if (borrar) Pregunta("¿Borrar el historial?", "Se pierden los sitios guardados de la última semana.", "Borrar", {
        Thread { Db.get(ctx).borrarSitios(); es.kalvo.airpods.Cambios.avisar() }.start()
        Toast.makeText(ctx, "Historial borrado", Toast.LENGTH_SHORT).show(); borrar = false
    }, alNo = { borrar = false })
}
