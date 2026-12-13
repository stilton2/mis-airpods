package es.kalvo.airpods.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.kalvo.airpods.Aap
import es.kalvo.airpods.AapConexion
import es.kalvo.airpods.Ajustes
import es.kalvo.airpods.Botones
import es.kalvo.airpods.Cambios
import es.kalvo.airpods.Estado
import es.kalvo.airpods.Lanzador
import es.kalvo.airpods.R
import es.kalvo.airpods.Vigia
import es.kalvo.airpods.haceTexto

/**
 * v1.2: «Doble toque». Lo que tienen ahora los AirPods (lo dicen ellos al conectar), cambiarlo, y qué abrir con el
 * doble toque cuando no suena nada. Una acción principal abajo: «Guardar en los AirPods».
 */
@Composable
fun DobleToquePantalla(alVolver: () -> Unit) {
    val ctx = LocalContext.current
    val version by Cambios.version.collectAsStateWithLifecycle()
    val reanudar = rememberReanudar()
    val e = remember { Estado.get(ctx) }
    if (version < 0 || reanudar < 0) return
    val listo = AapConexion.estado == "Listo"
    // v1.3: el S24 con One UI 8 no deja la conexión directa (hace falta One UI 9 / Android 17): se dice en llano.
    val sinSoporte = !listo && AapConexion.sinSoporte(ctx)
    val izqAhora = Aap.Toque.de(e.dtIzq)
    val derAhora = Aap.Toque.de(e.dtDer)
    var izq by remember(e.dtIzq, e.dtDer) { mutableStateOf(izqAhora ?: Aap.Toque.PAUSA) }
    var der by remember(e.dtIzq, e.dtDer) { mutableStateOf(derAhora ?: Aap.Toque.PAUSA) }
    var hoja by remember { mutableStateOf<String?>(null) }
    var asistente by remember { mutableStateOf(e.asistente) }
    var distinta by remember { mutableStateOf(e.accionDistinta) }
    var accIzq by remember { mutableStateOf(e.accionIzq) }
    var accDer by remember { mutableStateOf(e.accionDer) }
    val encima = Settings.canDrawOverlays(ctx)

    fun origen(): String = when {
        e.dtT == 0L -> "Aún no lo han dicho los AirPods"
        e.dtPedido -> "Mandado ${haceTexto(System.currentTimeMillis() - e.dtT)}, sin confirmar"
        else -> "Lo dicen los AirPods · ${haceTexto(System.currentTimeMillis() - e.dtT)}"
    }

    // Sin dato de los AirPods: lo de fábrica según Apple (AirPods 2: «doble toque para reproducir o pasar de canción»), como supuesto.
    val supuesto = "De fábrica suele ser «${Aap.Toque.SIGUIENTE.texto}» (supuesto)"
    val visto = if (e.dtVisto.isNotEmpty() && e.dtVistoT > 0) "Visto en este móvil: «${e.dtVisto}» · ${haceTexto(System.currentTimeMillis() - e.dtVistoT)}" else null

    val guardar: @Composable () -> Unit = {
        BotonPrincipal("Guardar en los AirPods", R.drawable.ic_ok, enabled = listo && (izq != izqAhora || der != derAhora || e.dtPedido)) {
            val ok = Ajustes.cambiarDobleToque(ctx, izq, der)
            Toast.makeText(ctx, if (ok) "Guardado. Pruébalo con un doble toque." else "No se pudo: conecta los AirPods", Toast.LENGTH_SHORT).show()
        }
    }
    Pantalla("Doble toque", alVolver, abajo = if (sinSoporte) null else guardar) {
        if (sinSoporte) item {
            Hueco(4)
            Bloque(Tono.AVISO, "Tu móvil aún no deja leer ni cambiar el doble toque. Llegará con One UI 9 (Android 17).")
        } else if (!listo) item { Hueco(4); Bloque(Tono.AVISO, "Conecta los AirPods para leer y cambiar el doble toque.") }
        grupo("Ahora tienen", "ahora") {
            val sub = if (e.dtT == 0L) supuesto else origen()
            fila { f -> FilaInfo(f, "Izquierdo: ${izqAhora?.texto ?: if (sinSoporte) "no se puede leer" else "no se sabe"}", sub, R.drawable.ic_oreja) }
            fila { f -> FilaInfo(f, "Derecho: ${derAhora?.texto ?: if (sinSoporte) "no se puede leer" else "no se sabe"}", sub, R.drawable.ic_oreja) }
            if (visto != null) fila { f -> FilaInfo(f, visto, "Doble toque con nada sonando", R.drawable.ic_info) }
        }
        if (sinSoporte) item {
            Nota("Para cambiarlo hoy hace falta un iPhone, iPad o Mac: Ajustes > Bluetooth > tus AirPods > Doble toque. Se queda guardado en los AirPods.")
        } else grupo("Cambiar", "cambiar") {
            fila { f -> FilaEnlace(f, "Izquierdo", izq.texto) { hoja = "izq" } }
            fila { f -> FilaEnlace(f, "Derecho", der.texto) { hoja = "der" } }
        }
        grupo("Sin música sonando", "asist") {
            fila { f ->
                FilaInterruptor(f, "Abrir el asistente", "Con doble toque y nada sonando", asistente) {
                    asistente = it; e.asistente = it
                    if (!it) Botones.parar(ctx)
                    Vigia.refrescar(ctx)
                }
            }
            if (asistente) {
                fila { f -> FilaEnlace(f, if (distinta) "Izquierdo abre" else "Qué abrir", Lanzador.texto(ctx, accIzq)) { hoja = "accIzq" } }
                fila { f -> FilaInterruptor(f, "Distinto en cada auricular", null, distinta) { distinta = it; e.accionDistinta = it } }
                if (distinta) fila { f -> FilaEnlace(f, "Derecho abre", Lanzador.texto(ctx, accDer)) { hoja = "accDer" } }
            }
        }
        if (asistente) {
            if (!encima) item {
                Hueco(); Bloque(Tono.AVISO, "Da «Mostrar encima» para que Android deje abrir el asistente con la pantalla apagada o en otra app.")
                BotonTexto("Dar «Mostrar encima»") {
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                }
            }
            if (izqAhora == Aap.Toque.ASISTENTE || derAhora == Aap.Toque.ASISTENTE) item {
                Nota("Un auricular con «Asistente de voz» abre el asistente de Android siempre, también con música. Esto vale con pausa, siguiente o anterior.")
            }
            item {
                Nota(if (e.pulsacionesVistas > 0) "Se sabe qué auricular tocas: los AirPods lo dicen por la conexión directa."
                else "Se sabe qué auricular tocas si cada uno tiene una acción distinta (p. ej. izquierdo pausa, derecho siguiente). Si no, abre lo del izquierdo.")
            }
            if (Botones.ultimo.isNotEmpty()) item { Nota("Último: ${Botones.ultimo}") }
        }
    }

    val toques = Aap.Toque.entries.map { OpcionHoja(it.name, it.texto) }
    when (hoja) {
        "izq" -> HojaElegir("Doble toque en el izquierdo", toques, izq.name, { izq = Aap.Toque.valueOf(it); hoja = null }, { hoja = null })
        "der" -> HojaElegir("Doble toque en el derecho", toques, der.name, { der = Aap.Toque.valueOf(it); hoja = null }, { hoja = null })
        "accIzq", "accDer" -> {
            val esIzq = hoja == "accIzq"
            val ops = Lanzador.opciones(ctx).map { OpcionHoja(it.id, it.texto, it.sub) } + OpcionHoja("otra", "Otra app…", "Elige cualquier app")
            HojaElegir(if (esIzq && !distinta) "Qué abrir" else if (esIzq) "El izquierdo abre" else "El derecho abre", ops,
                if (esIzq) accIzq else accDer, { id ->
                    if (id == "otra") hoja = if (esIzq) "appIzq" else "appDer"
                    else { if (esIzq) { accIzq = id; e.accionIzq = id } else { accDer = id; e.accionDer = id }; hoja = null }
                }, { hoja = null })
        }
        "appIzq", "appDer" -> {
            val esIzq = hoja == "appIzq"
            val apps = remember { appsConIcono(ctx) }
            HojaElegir("Elige una app", apps, null, { id ->
                if (esIzq) { accIzq = id; e.accionIzq = id } else { accDer = id; e.accionDer = id }; hoja = null
            }, { hoja = null })
        }
    }
}

/** Apps con icono en el menú de apps, por nombre. */
private fun appsConIcono(ctx: android.content.Context): List<OpcionHoja> {
    val pm = ctx.packageManager
    val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(i, 0).map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
        .distinctBy { it.first }.filter { it.first != ctx.packageName }.sortedBy { it.second.lowercase() }
        .map { OpcionHoja("app:${it.first}", it.second) }
}
