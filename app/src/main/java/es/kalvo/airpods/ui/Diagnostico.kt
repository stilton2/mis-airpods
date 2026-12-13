package es.kalvo.airpods.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import es.kalvo.airpods.AapConexion
import es.kalvo.airpods.Apple
import es.kalvo.airpods.Cambios
import es.kalvo.airpods.Motor
import es.kalvo.airpods.Vigia
import es.kalvo.airpods.Botones
import es.kalvo.airpods.Llamadas
import es.kalvo.airpods.Seguimiento
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import es.kalvo.airpods.Db
import es.kalvo.airpods.Escaneo
import es.kalvo.airpods.FABRICANTE_APPLE
import es.kalvo.airpods.Estado
import es.kalvo.airpods.Linea
import es.kalvo.airpods.R
import es.kalvo.airpods.haceTexto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private class Crudo(val t: Long, val rssi: Int, val hex: String, val texto: String, val mac: String)

private val HORA = SimpleDateFormat("HH:mm:ss", Locale("es", "ES"))
private fun hora(t: Long) = HORA.format(Date(t))

/** Para probar: anuncios BLE crudos y decodificados en vivo + registro de eventos. */
@Composable
fun Diagnostico(alVolver: () -> Unit) {
    val ctx = LocalContext.current
    val vivos = remember { mutableStateListOf<Crudo>() }
    var registro by remember { mutableStateOf(emptyList<Linea>()) }
    var escanea by remember { mutableStateOf(false) }
    // Otros anuncios de Apple (iPhones, relojes de alrededor): solo se cuentan por tipo, no llenan la lista.
    val otros = remember { androidx.compose.runtime.mutableStateMapOf<String, Int>() }

    var sinFiltro by remember { mutableStateOf(false) }
    val version by Cambios.version.collectAsStateWithLifecycle()
    var paquetes by remember { mutableStateOf(emptyList<AapConexion.Paquete>()) }
    LaunchedEffect(version) { paquetes = AapConexion.paquetes() }

    DisposableEffect(sinFiltro) {
        vivos.clear(); otros.clear()
        val cb = object : ScanCallback() {
            override fun onBatchScanResults(l: MutableList<ScanResult>) { l.forEach { onScanResult(0, it) } }
            override fun onScanResult(tipo: Int, r: ScanResult) {
                val d = r.scanRecord?.getManufacturerSpecificData(FABRICANTE_APPLE) ?: return
                val p = Apple.decodificar(d, r.rssi, System.currentTimeMillis())
                // La direccion se recorta: solo sirve para distinguir aparatos distintos en pantalla.
                val id = (r.device?.address ?: "").takeLast(5)
                if (d.isEmpty() || (d[0].toInt() and 0xFF) != 0x07) {
                    val k = if (d.isEmpty()) "vacío" else "%02X".format(d[0].toInt() and 0xFF)
                    otros[k] = (otros[k] ?: 0) + 1
                    // Lo de Apple muy cerca (la caja pegada al móvil) se enseña en crudo, para ver qué emite de verdad.
                    if (r.rssi < -60) return
                    vivos.add(0, Crudo(System.currentTimeMillis(), r.rssi, Apple.hex(d), "Apple tipo $k (cerca)", id))
                    while (vivos.size > 40) vivos.removeAt(vivos.size - 1)
                    return
                }
                // v1.3: se marca lo que la app ignora (otro modelo) y si el chip da la dirección de los AirPods emparejados.
                val est = Estado.get(ctx)
                val marca = when {
                    p == null -> ""
                    est.direccion.isNotEmpty() && (r.device?.address ?: "").equals(est.direccion, ignoreCase = true) -> " · SON LOS TUYOS (dirección)"
                    est.modeloBle != 0 && p.modelo != est.modeloBle -> " · otro modelo: se ignora"
                    else -> ""
                }
                vivos.add(0, Crudo(System.currentTimeMillis(), r.rssi, Apple.hex(d), (p?.let { Apple.describir(it) } ?: "Apple, no es de AirPods") + marca, id))
                while (vivos.size > 40) vivos.removeAt(vivos.size - 1)
            }
        }
        escanea = iniciarVivo(ctx, cb, sinFiltro)
        val vaciar = Thread {
            // Como CAPod: con entrega por tandas, se vacía la tanda pendiente a menudo para verlo «en vivo».
            try { while (true) { Thread.sleep(1000); flushVivo(ctx, cb) } } catch (_: InterruptedException) { }
        }.apply { isDaemon = true; start() }
        onDispose { vaciar.interrupt(); detenerVivo(ctx, cb) }
    }
    LaunchedEffect(Unit) { while (true) { registro = withContext(Dispatchers.IO) { Db.get(ctx).registro() }; delay(2000) } }

    val e = Estado.get(ctx)
    var alReves by remember { mutableStateOf(e.dtAlReves) }
    var reclamar by remember { mutableStateOf(e.reclamar) }
    var canal by remember { mutableStateOf(e.canalVoz.coerceIn(0, Llamadas.CANALES.size - 1)) }
    val fuerte = vivos.filter { System.currentTimeMillis() - it.t < 15_000 }.maxByOrNull { it.rssi }

    Pantalla("Diagnóstico", alVolver, abajo = {
        BotonPrincipal("Copiar todo", R.drawable.ic_lista) {
            val txt = informe(ctx, vivos, registro)
            ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Diagnóstico AirPods", txt))
            Toast.makeText(ctx, "Copiado", Toast.LENGTH_SHORT).show()
        }
    }) {
        item { Bloque(if (escanea) Tono.OK else Tono.AVISO,
            if (escanea) "Con los AirPods conectados mira «Conexión directa». Abre y cierra la tapa, saca y mete un auricular, y mira qué cambia."
            else "No puedo escuchar: falta el permiso de Bluetooth o el Bluetooth está apagado.") }
        grupo("Conexión directa con los AirPods (AAP)", "aap") {
            val listo = AapConexion.estado == "Listo"
            fila { f -> FilaInfo(f, "Estado: ${AapConexion.estado}",
                if (AapConexion.desde > 0) "desde las ${hora(AapConexion.desde)}" + (if (AapConexion.via.isNotEmpty()) " · socket por ${AapConexion.via}" else "") else "Solo funciona con los AirPods conectados al móvil",
                if (listo) R.drawable.ic_ok else R.drawable.ic_info, if (listo) Tono.OK else Tono.NORMAL) }
            fila { f -> FilaInfo(f, "Vigilancia (servicio)", (if (Vigia.activo) "En marcha" else "Parada") +
                " · AirPods ${if (e.conectado) "conectados" else "no conectados"} · paquetes recibidos ${AapConexion.recibidos}") }
            if (AapConexion.sinSoporte(ctx)) fila { f -> FilaInfo(f, "Este móvil no deja la conexión directa",
                "Falta un arreglo de Bluetooth de Google (marzo de 2026). En Samsung llega con One UI 9 (Android 17). Se prueba una vez en cada conexión.",
                R.drawable.ic_aviso, Tono.AVISO) }
            if (AapConexion.ultimoError.isNotEmpty()) fila { f -> FilaInfo(f, "Último fallo", AapConexion.ultimoError, R.drawable.ic_aviso, Tono.AVISO) }
            fila { f -> FilaEnlace(f, "Conectar ahora", "Si los AirPods están conectados y aquí no pone «Listo». Con todos los reintentos", R.drawable.ic_cargador) {
                e.aapSinSoporte = ""
                Vigia.arrancar(ctx)
                Toast.makeText(ctx, "Buscando los AirPods conectados", Toast.LENGTH_SHORT).show()
            } }
        }
        grupo("Ajustes que dicen los AirPods (v1.2)", "ajustes") {
            val ctl = AapConexion.controles.entries.sortedBy { it.key }
            if (ctl.isEmpty()) fila { f -> FilaInfo(f, "Ninguno todavía", "Los mandan solos al conectar") }
            ctl.forEach { (id, hex) -> fila { f -> FilaInfo(f, "Ajuste 0x%02X".format(id), hex) } }
            fila { f -> FilaInterruptor(f, "Doble toque: izquierdo y derecho al revés", "Si al cambiarlo en la app sale cambiado en los AirPods", alReves) {
                alReves = it; e.dtAlReves = it
                val i = e.dtIzq; e.dtIzq = e.dtDer; e.dtDer = i
            } }
            fila { f -> FilaInterruptor(f, "Reclamar el doble toque sin música (0x39)", "Para saber qué auricular se toca. Apagado: solo botones multimedia", reclamar) {
                reclamar = it; e.reclamar = it
                if (!it) Botones.soltar() else Botones.revisar()
            } }
            fila { f -> FilaInfo(f, "Doble toque sin música", (if (Botones.activo()) "en marcha" else "parado") + (if (Botones.dueno) " · recibe los botones" else "") +
                (if (e.pulsacionesVistas > 0) " · pulsaciones AAP vistas" else " · sin pulsaciones AAP") + (if (Botones.ultimo.isNotEmpty()) "\n${Botones.ultimo}" else "")) }
            fila { f -> FilaInfo(f, "Te dejas la caja", (if (Seguimiento.enMarcha) "vigilando la ubicación" else "sin vigilar") +
                (if (e.olvidoLejosDesde > 0) " · lejos desde las ${hora(e.olvidoLejosDesde)}" else "")) }
            fila { f -> FilaEnlace(f, "Probar la voz de «quién llama»", "Dice «Te llama Contacto de prueba» por el canal: ${Llamadas.CANALES[canal]}", R.drawable.ic_info) {
                Llamadas.probar(ctx)
            } }
            fila { f -> FilaEnlace(f, "Cambiar canal de la voz", "Ahora: ${Llamadas.CANALES[canal]}. Prueba otro si no se oye en el auricular durante el tono", R.drawable.ic_lista) {
                canal = (canal + 1) % Llamadas.CANALES.size; e.canalVoz = canal
            } }
        }
        grupo("Paquetes AAP (${paquetes.size})", "paq") {
            if (paquetes.isEmpty()) fila { f -> FilaInfo(f, "Ninguno todavía", "→ = lo que manda el móvil, ← = lo que contestan los AirPods") }
            paquetes.take(30).forEach { q ->
                fila { f -> FilaInfo(f, "${hora(q.t)}  ${if (q.sale) "→" else "←"}  ${q.texto}", q.hex) }
            }
        }
        grupo("Escaneo Bluetooth (anuncios)", "esc") {
            fila { f -> FilaInterruptor(f, "Sin filtro", "Como v1.0. Apagado = filtro y tandas de CAPod", sinFiltro) { sinFiltro = it } }
            fila { f -> FilaInfo(f, "El chip filtra / entrega por tandas",
                "${if (Escaneo.filtroPorHardware(ctx)) "sí" else "no"} / ${if (Escaneo.tandasPorHardware(ctx)) "sí" else "no"} · escaneo rápido ${if (Escaneo.rapidoEnMarcha) "en marcha" else "parado"}") }
        }
        grupo("Estado guardado", "estado") {
            val u = e.ultimo
            fila { f -> FilaInfo(f, "Último dato", u?.let { Apple.describir(it) + " · " + haceTexto(System.currentTimeMillis() - it.t) } ?: "ninguno") }
            fila { f -> FilaInfo(f, "Vehículo / caja en vehículo / conectado", "${e.enVehiculo} / ${e.cajaEnVehiculo} / ${e.conectado}") }
            fila { f -> FilaInfo(f, "Escaneo y actividad", if (Vigia.activo) "En marcha: los AirPods están conectados"
                else if (e.actividadHasta > System.currentTimeMillis()) "Escaneo parado · actividad hasta las ${hora(e.actividadHasta)} (la caja va en el vehículo)"
                else "Parados: con los AirPods desconectados no se usa ni escaneo ni ubicación") }
            fila { f -> FilaInfo(f, "Qué anuncios se leen", (if (e.modeloBle == 0) "Cualquier modelo (aún sin saber el tuyo; votos ${Motor.votosModelo} de ${es.kalvo.airpods.Aprender.VECES})"
                else "Solo ${Apple.nombreModelo(e.modeloBle)} (${e.modeloOrigen.ifEmpty { "?" }})") + " · de otros modelos descartados: ${Motor.ajenos}" +
                " · dirección reconocida: ${if (Motor.resueltos > 0) "sí (${Motor.resueltos})" else "aún no"}") }
        }
        grupo("Otros de Apple (no AirPods)", "otros") {
            fila { f -> FilaInfo(f, "Por tipo", if (otros.isEmpty()) "ninguno" else otros.entries.sortedBy { it.key }.joinToString("  ") { "${it.key}: ${it.value}" }) }
        }
        grupo("Anuncios de Apple en vivo (${vivos.size})", "vivo") {
            if (vivos.isEmpty()) fila { f -> FilaInfo(f, "Nada todavía", "Acerca la caja y ábrela") }
            vivos.take(25).forEach { c ->
                fila { f -> FilaInfo(f, "${hora(c.t)}  señal ${c.rssi}  ${c.mac}" + if (c === fuerte) "  ★ más fuerte" else "", c.texto + "\n" + c.hex) }
            }
        }
        grupo("Registro de eventos", "reg") {
            if (registro.isEmpty()) fila { f -> FilaInfo(f, "Vacío", "Aquí saldrán sitios guardados, conexiones y avisos") }
            registro.take(60).forEach { l -> fila { f -> FilaInfo(f, hora(l.t), l.texto) } }
        }
    }
}

@SuppressLint("MissingPermission")
private fun iniciarVivo(ctx: Context, cb: ScanCallback, sinFiltro: Boolean): Boolean {
    if (!Escaneo.tiene(ctx, android.Manifest.permission.BLUETOOTH_SCAN)) return false
    val ad = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
    if (!ad.isEnabled) return false
    return runCatching {
        if (sinFiltro) ad.bluetoothLeScanner!!.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
        else ad.bluetoothLeScanner!!.startScan(if (Escaneo.filtroPorHardware(ctx)) Escaneo.filtros() else emptyList(), Escaneo.ajustes(ctx, rapido = true), cb)
        true
    }.getOrDefault(false)
}

@SuppressLint("MissingPermission")
private fun flushVivo(ctx: Context, cb: ScanCallback) {
    runCatching { ctx.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner?.flushPendingScanResults(cb) }
}

@SuppressLint("MissingPermission")
private fun detenerVivo(ctx: Context, cb: ScanCallback) {
    runCatching { ctx.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner?.stopScan(cb) }
}

private fun informe(ctx: Context, vivos: List<Crudo>, reg: List<Linea>): String = buildString {
    val e = Estado.get(ctx)
    appendLine("Mis AirPods diagnóstico · ${Build.MODEL} · Android ${Build.VERSION.RELEASE}")
    appendLine("Último dato: " + (e.ultimo?.let { Apple.describir(it) + " | " + it.hex } ?: "ninguno"))
    appendLine("enVehiculo=${e.enVehiculo} cajaEnVehiculo=${e.cajaEnVehiculo} conectado=${e.conectado}")
    appendLine("AAP: ${AapConexion.estado} via=${AapConexion.via} recibidos=${AapConexion.recibidos} error=${AapConexion.ultimoError} vigia=${Vigia.activo}")
    appendLine("Chip: filtro=${Escaneo.filtroPorHardware(ctx)} tandas=${Escaneo.tandasPorHardware(ctx)} rapido=${Escaneo.rapidoEnMarcha}")
    appendLine("v1.2: dobleToque izq=${e.dtIzq} der=${e.dtDer} pedido=${e.dtPedido} alReves=${e.dtAlReves} asistente=${e.asistente} reclamar=${e.reclamar} pulsAAP=${e.pulsacionesVistas > 0} botones=${Botones.activo()}/${Botones.dueno} ultimo=${Botones.ultimo}")
    appendLine("v1.3: sinSoporteAAP=${AapConexion.sinSoporte(ctx)} modeloBle=0x%04X origen=${e.modeloOrigen} ajenos=${Motor.ajenos} resueltos=${Motor.resueltos} actividadHasta=${e.actividadHasta} dtVisto=${e.dtVisto} tonoSilenciado=${e.tonoSilenciado}".format(e.modeloBle))
    appendLine("v1.2: olvido=${e.avisoOlvido} seguimiento=${Seguimiento.enMarcha} lejosDesde=${e.olvidoLejosDesde} quienLlama=${e.quienLlama} canal=${e.canalVoz} usoDesde=${e.usoDesde} seguido=${e.seguidoDesde}")
    appendLine("--- ajustes AAP ---")
    AapConexion.controles.entries.sortedBy { it.key }.forEach { appendLine("0x%02X: %s".format(it.key, it.value)) }
    appendLine("--- paquetes AAP ---")
    AapConexion.paquetes().forEach { appendLine("${hora(it.t)} ${if (it.sale) ">" else "<"} ${it.hex} | ${it.texto}") }
    appendLine("--- anuncios en vivo ---")
    vivos.forEach { appendLine("${hora(it.t)} rssi=${it.rssi} ${it.mac} ${it.hex} | ${it.texto}") }
    appendLine("--- registro ---")
    reg.forEach { appendLine("${hora(it.t)} ${it.texto}") }
}
