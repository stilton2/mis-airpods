package es.kalvo.airpods.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import es.kalvo.airpods.Escaneo
import es.kalvo.airpods.R

/** Cada permiso, con su explicacion en llano ANTES de pedirlo. */
class Permiso(
    val id: String, val titulo: String, val porque: String, val esencial: Boolean,
    val permisos: List<String>, val aparte: Boolean = false,
)

object Permisos {
    val lista = listOf(
        Permiso("bt", "Bluetooth", "Para leer tus AirPods: batería y si están dentro o fuera de la caja.", true,
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)),
        Permiso("loc", "Ubicación precisa", "Para apuntar dónde está la caja cuando sacas un auricular. Solo se guarda en el móvil.", true,
            listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)),
        Permiso("bg", "Ubicación siempre", "Para apuntar el sitio con la app cerrada. En la pantalla que se abre, elige «Permitir siempre».", true,
            listOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), aparte = true),
        Permiso("act", "Actividad física", "Para saber si vas en vehículo o andando y avisarte si la caja se queda en el coche.", true,
            listOf(Manifest.permission.ACTIVITY_RECOGNITION)),
        Permiso("not", "Notificaciones", "Para avisarte de batería baja y de la caja olvidada.", false,
            listOf(Manifest.permission.POST_NOTIFICATIONS)),
        Permiso("sup", "Mostrar encima de otras apps", "Opcional: para la ventanita de batería al abrir la tapa. Sin esto sale como notificación.", false,
            emptyList(), aparte = true),
        Permiso("bat", "Sin límite de batería", "Opcional: para que Samsung no duerma la app y lea los AirPods con la app cerrada.", false,
            emptyList(), aparte = true),
    )

    fun concedido(ctx: Context, p: Permiso): Boolean =
        when (p.id) {
            "sup" -> Settings.canDrawOverlays(ctx)
            "bat" -> ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
            else -> p.permisos.all { Escaneo.tiene(ctx, it) }
        }

    fun faltaEsencial(ctx: Context) = lista.any { it.esencial && !concedido(ctx, it) }

    fun ajustesDeApp(ctx: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
}

/** Se repinta cuando vuelves a la app (por si cambiaste algo en Ajustes). */
@Composable
fun rememberReanudar(): Int {
    var n by remember { mutableIntStateOf(0) }
    val dueno = LocalLifecycleOwner.current
    DisposableEffect(dueno) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) n++ }
        dueno.lifecycle.addObserver(o)
        onDispose { dueno.lifecycle.removeObserver(o) }
    }
    return n
}

@Composable
fun PermisosPantalla(alVolver: () -> Unit) {
    val ctx = LocalContext.current
    var tic by remember { mutableIntStateOf(0) }
    val reanudar = rememberReanudar()
    val lanzar = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        tic++; Thread { Escaneo.arrancarTodo(ctx.applicationContext) }.start()
    }
    val repinta = reanudar + tic  // leerlos hace que la pantalla se repinte
    if (repinta < 0) return
    val faltan = Permisos.faltaEsencial(ctx)
    val locOk = Permisos.concedido(ctx, Permisos.lista[1])

    Pantalla("Permisos", alVolver) {
        item { Hueco(4); Bloque(if (faltan) Tono.AVISO else Tono.OK,
            if (faltan) "Faltan permisos. Sin ellos la app no puede vigilar tus AirPods." else "Todo lo necesario está concedido.") }
        grupo(null, "permisos") {
            Permisos.lista.forEach { p ->
                val ok = Permisos.concedido(ctx, p)
                val bloqueado = p.id == "bg" && !locOk
                fila { formas ->
                    FilaEnlace(
                        formas, p.titulo + if (ok) " · concedido" else "",
                        sub = if (bloqueado) "Primero la ubicación precisa. ${p.porque}" else p.porque + if (!p.esencial) " (opcional)" else "",
                        icono = if (ok) R.drawable.ic_ok else if (p.esencial) R.drawable.ic_aviso else R.drawable.ic_info,
                        tono = if (ok) Tono.OK else if (p.esencial) Tono.AVISO else Tono.NORMAL,
                    ) {
                        if (ok || bloqueado) return@FilaEnlace
                        when (p.id) {
                            "sup" -> ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                            "bat" -> runCatching {
                                ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                            }.recoverCatching { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                            else -> lanzar.launch(p.permisos.toTypedArray())
                        }
                    }
                }
            }
        }
        item { Nota("Toca un permiso para darlo. Si el sistema ya no te lo pregunta, ábrelo desde Ajustes de la app.") }
        item { BotonTexto("Abrir Ajustes de la app") { ctx.startActivity(Permisos.ajustesDeApp(ctx)) } }
    }
}
