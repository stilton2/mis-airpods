package es.kalvo.airpods.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.kalvo.airpods.Aap
import es.kalvo.airpods.AapConexion
import es.kalvo.airpods.Ajustes
import es.kalvo.airpods.Cambios
import es.kalvo.airpods.Estado
import es.kalvo.airpods.Microfono
import es.kalvo.airpods.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** v1.2: cambiar el nombre de los AirPods (lo guardan ellos; mensaje AAP 0x1A). */
@Composable
fun NombrePantalla(alVolver: () -> Unit) {
    val ctx = LocalContext.current
    val version by Cambios.version.collectAsStateWithLifecycle()
    val e = remember { Estado.get(ctx) }
    var nombre by remember { mutableStateOf(e.nombre) }
    var resultado by remember { mutableStateOf<String?>(null) }
    if (version < 0) return
    val listo = AapConexion.estado == "Listo"
    val limpio = nombre.trim()
    val error = when {
        limpio.isEmpty() -> "Escribe un nombre"
        limpio.length > 32 -> "Como mucho 32 letras"
        else -> null
    }

    Pantalla("Nombre", alVolver, abajo = {
        BotonPrincipal("Cambiar el nombre", R.drawable.ic_ok, enabled = listo && error == null && limpio != e.nombre) {
            resultado = Ajustes.cambiarNombre(ctx, limpio)
        }
    }) {
        if (!listo && AapConexion.sinSoporte(ctx)) item {
            Hueco(4)
            Bloque(Tono.AVISO, "Tu móvil aún no deja cambiarles el nombre desde una app. Llegará con One UI 9 (Android 17).")
            Nota("Mientras, cámbialo solo para este móvil en Ajustes > Conexiones > Bluetooth > rueda de los AirPods > Cambiar nombre.")
        } else if (!listo) item { Hueco(4); Bloque(Tono.AVISO, "Conecta los AirPods para cambiarles el nombre.") }
        item { Hueco(); Campo(nombre, { nombre = it; resultado = null }, "Nombre de los AirPods", error = if (nombre.isEmpty()) null else error,
            ayuda = if (e.nombre.isNotEmpty()) "Ahora: ${e.nombre}" else null) }
        resultado?.let { r -> item { Hueco(); Bloque(if (r.startsWith("Hecho")) Tono.OK else Tono.AVISO, r) } }
        item { Nota("Lo guardan los AirPods y lo verán otros móviles. La app los sigue reconociendo aunque quites «AirPods» del nombre.") }
    }
}

/** v1.2: «Probar micrófono»: graba unos segundos por los AirPods, lo escuchas y dice qué auricular lleva el micrófono. */
@Composable
fun MicroPantalla(alVolver: () -> Unit) {
    val ctx = LocalContext.current
    val version by Cambios.version.collectAsStateWithLifecycle()
    val alcance = rememberCoroutineScope()
    var grabando by remember { mutableStateOf(false) }
    var oyendo by remember { mutableStateOf(false) }
    var progreso by remember { mutableFloatStateOf(0f) }
    var res by remember { mutableStateOf<Microfono.Resultado?>(null) }
    var quien by remember { mutableStateOf("") }
    if (version < 0) return
    val u = Estado.get(ctx).ultimo

    fun grabar() {
        grabando = true; res = null; progreso = 0f
        quien = Microfono.quien(Estado.get(ctx).ultimo)
        alcance.launch {
            val r = withContext(Dispatchers.IO) { Microfono.grabar(ctx, 5) { p -> progreso = p } }
            // Lo que dijeron los AirPods al acabar (el micrófono puede cambiar al abrir el enlace de llamada).
            quien = Microfono.quien(Estado.get(ctx).ultimo)
            res = r; grabando = false
        }
    }
    val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { si -> if (si) grabar() }

    Pantalla("Probar micrófono", alVolver, abajo = {
        BotonPrincipal(if (grabando) "Grabando…" else "Grabar 5 segundos", R.drawable.ic_mic, enabled = !grabando && !oyendo) {
            if (Microfono.tienePermiso(ctx)) grabar() else pedir.launch(Manifest.permission.RECORD_AUDIO)
        }
        val r = res
        if (r != null && r.ok) BotonSecundario(if (oyendo) "Sonando…" else "Escuchar lo grabado", R.drawable.ic_ver, enabled = !oyendo && !grabando) {
            oyendo = true
            alcance.launch { withContext(Dispatchers.IO) { runCatching { Microfono.escuchar(r.muestras) } }; oyendo = false }
        }
    }) {
        grupo("Ahora", "ahora") {
            fila { f -> FilaInfo(f, Microfono.quien(u), "Lo dicen los AirPods", R.drawable.ic_mic) }
            AapConexion.controles[Aap.CTRL_MODO_MIC]?.let { hex ->
                val v = hex.split(" ").getOrNull(7)?.toIntOrNull(16) ?: -1
                fila { f -> FilaInfo(f, "Modo del micrófono: ${Ajustes.modoMic(v)}", null, R.drawable.ic_info) }
            }
        }
        if (grabando) item { Hueco(); LinearWavyProgressIndicator(progress = { progreso }, modifier = Modifier.fillMaxWidth()) }
        res?.let { r ->
            item { Hueco(); Bloque(when { !r.ok -> Tono.ERROR; r.pico < 0.01f -> Tono.AVISO; else -> Tono.OK },
                if (r.ok) "${r.nivel}. Grabado por ${r.por}.\n$quien" else r.nivel) }
        }
        item { Nota("Para probar el izquierdo, ponte solo el izquierdo y graba. Luego el derecho. La grabación no se guarda.") }
        item { Nota("Mientras graba se corta la música: es como una llamada.") }
    }
}
