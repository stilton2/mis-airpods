package es.kalvo.airpods

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.DetectedActivity

/** Escaneo BLE (como CAPod): barato con la app cerrada (PendingIntent) y rápido con los AirPods conectados; y reconocimiento de actividad. */
object Escaneo {
    private const val ACCION_ESCANEO = "es.kalvo.airpods.ESCANEO"
    private const val ACCION_ACTIVIDAD = "es.kalvo.airpods.ACTIVIDAD"

    fun tiene(ctx: Context, permiso: String) = ctx.checkSelfPermission(permiso) == PackageManager.PERMISSION_GRANTED

    /**
     * Filtro de CAPod (`pods/core/apple/ble/protocol/ProximityPairing.kt` getBleScanFilter): 27 bytes «07 19 00…» con máscara
     * «01 01 00…». Solo mira el bit 0 de los dos primeros bytes: deja pasar el tipo 07 de largo 0x19 (y algo más, que se
     * descarta al decodificar). v1.0 usaba «07» con máscara «FF»; en el S24 ese filtro dio 0 resultados.
     */
    fun filtros(): List<ScanFilter> {
        val datos = ByteArray(27).apply { this[0] = 0x07; this[1] = 0x19 }
        val mascara = ByteArray(27).apply { this[0] = 1; this[1] = 1 }
        return listOf(ScanFilter.Builder().setManufacturerData(FABRICANTE_APPLE, datos, mascara).build())
    }

    /**
     * Ajustes como CAPod (`common/bluetooth/BleScanner.kt`): todas las coincidencias, modo «sticky» o «aggressive» y
     * máximo de anuncios; y entrega por tandas (setReportDelay) si el chip lo hace por hardware. En el S24 CAPod solo
     * recibió anuncios así, por tandas (dumpsys: «Batch Scan», 10 resultados con la tapa abierta; nuestro escaneo normal: 0).
     */
    fun ajustes(ctx: Context, rapido: Boolean): ScanSettings {
        val ad = ctx.getSystemService(BluetoothManager::class.java)?.adapter
        val tandas = runCatching { ad?.isOffloadedScanBatchingSupported == true }.getOrDefault(false)
        return ScanSettings.Builder().apply {
            setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            if (rapido) { setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY); setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE) }
            else { setScanMode(ScanSettings.SCAN_MODE_LOW_POWER); setMatchMode(ScanSettings.MATCH_MODE_STICKY) }
            setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
            if (tandas) setReportDelay(if (rapido) 500L else 2000L)
        }.build()
    }

    /** Si el filtro va por hardware (si no, CAPod filtra a mano; aquí lo hace el decodificador). */
    fun filtroPorHardware(ctx: Context) =
        runCatching { ctx.getSystemService(BluetoothManager::class.java)?.adapter?.isOffloadedFilteringSupported == true }.getOrDefault(false)
    fun tandasPorHardware(ctx: Context) =
        runCatching { ctx.getSystemService(BluetoothManager::class.java)?.adapter?.isOffloadedScanBatchingSupported == true }.getOrDefault(false)

    private fun pendiente(ctx: Context, accion: String, codigo: Int) = PendingIntent.getBroadcast(
        ctx, codigo, Intent(ctx, if (codigo == 1) EscaneoReceiver::class.java else ActividadReceiver::class.java).setAction(accion),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    /** Hay unos AirPods emparejados (solo entonces gasta bateria escaneando). */
    @SuppressLint("MissingPermission")
    fun hayAirPodsEmparejados(ctx: Context): Boolean {
        if (!tiene(ctx, Manifest.permission.BLUETOOTH_CONNECT)) return false
        val ad = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
        return runCatching { ad.bondedDevices.any { esNuestros(ctx, it) } }.getOrDefault(false)
    }

    /** v1.4: también Beats (Powerbeats, Beats Fit Pro…), que la app ya sabe leer. */
    fun esAirPods(nombre: String?) = nombre != null && (nombre.contains("airpods", ignoreCase = true) || nombre.contains("beats", ignoreCase = true))

    /** v1.2: por el nombre o por la dirección guardada (por si se les cambia el nombre y ya no pone «AirPods»). */
    @SuppressLint("MissingPermission")
    fun esNuestros(ctx: Context, dev: android.bluetooth.BluetoothDevice?): Boolean {
        if (dev == null) return false
        val dir = Estado.get(ctx).direccion
        return (dir.isNotEmpty() && runCatching { dev.address }.getOrNull() == dir) || esAirPods(runCatching { dev.name }.getOrNull())
    }

    /**
     * Escaneo en segundo plano con PendingIntent (sigue con la app cerrada). v1.3: ya NO está siempre en marcha; solo de
     * reserva si los AirPods están conectados y Android no deja arrancar el servicio [Vigia]. Se quita al desconectar.
     */
    @SuppressLint("MissingPermission")
    fun iniciar(ctx: Context): Boolean {
        if (!tiene(ctx, Manifest.permission.BLUETOOTH_SCAN)) return false
        val ad = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
        if (!ad.isEnabled || !hayAirPodsEmparejados(ctx) || !Estado.get(ctx).conectado) return false
        // Como CAPod: si el chip no filtra por hardware, escaneo sin filtro y se filtra al decodificar.
        val f = if (filtroPorHardware(ctx)) filtros() else emptyList()
        val ok = runCatching { ad.bluetoothLeScanner!!.startScan(f, ajustes(ctx, rapido = false), pendiente(ctx, ACCION_ESCANEO, 1)) == 0 }.getOrDefault(false)
        Rastro.i("Escaneo de fondo (reserva): ${if (ok) "en marcha" else "no arrancó"}")
        return ok
    }

    // ---- escaneo rápido mientras los AirPods están conectados (dentro del servicio Vigia) ----
    private var rapido: ScanCallback? = null
    private val hiloPrincipal = Handler(Looper.getMainLooper())
    private val vaciar = object : Runnable {
        @SuppressLint("MissingPermission")
        override fun run() {
            val cb = rapido ?: return
            // CAPod vacía la tanda pendiente cada 500 ms en modo rápido.
            runCatching { BluetoothAdapterOf.scanner()?.flushPendingScanResults(cb) }
            hiloPrincipal.postDelayed(this, 1000)
        }
    }

    private object BluetoothAdapterOf {
        var ctx: Context? = null
        fun scanner() = ctx?.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner
    }

    @SuppressLint("MissingPermission")
    @Synchronized fun iniciarRapido(ctx: Context) {
        if (rapido != null || !tiene(ctx, Manifest.permission.BLUETOOTH_SCAN)) return
        val app = ctx.applicationContext
        BluetoothAdapterOf.ctx = app
        val cb = object : ScanCallback() {
            override fun onScanResult(tipo: Int, r: ScanResult) = recibir(app, listOf(r))
            override fun onBatchScanResults(l: MutableList<ScanResult>) = recibir(app, l)
        }
        val f = if (filtroPorHardware(app)) filtros() else emptyList()
        val ok = runCatching { BluetoothAdapterOf.scanner()!!.startScan(f, ajustes(app, rapido = true), cb); true }.getOrDefault(false)
        if (ok) { rapido = cb; hiloPrincipal.postDelayed(vaciar, 1000) }
        Rastro.i("Escaneo rápido (AirPods conectados): ${if (ok) "en marcha" else "no arrancó"}")
    }

    @SuppressLint("MissingPermission")
    @Synchronized fun pararRapido(ctx: Context) {
        val cb = rapido ?: return
        rapido = null
        hiloPrincipal.removeCallbacks(vaciar)
        runCatching { BluetoothAdapterOf.scanner()?.stopScan(cb) }
        Rastro.i("Escaneo rápido: parado")
    }

    val rapidoEnMarcha get() = rapido != null

    private fun recibir(ctx: Context, l: List<ScanResult>) {
        val pods = l.mapNotNull { r ->
            val d = r.scanRecord?.getManufacturerSpecificData(FABRICANTE_APPLE) ?: return@mapNotNull null
            Apple.decodificar(d, r.rssi, System.currentTimeMillis(), dir(r))
        }
        if (pods.isNotEmpty()) Thread { runCatching { Motor.anuncios(ctx, pods) } }.start()
    }

    /** Dirección del anuncio (si el chip la resuelve con la clave del emparejado, es la de nuestros AirPods). */
    fun dir(r: ScanResult): String = runCatching { r.device?.address }.getOrNull() ?: ""

    /** Quita el escaneo de fondo (PendingIntent). También quita el que dejaron puesto la v1.0–v1.2 (siempre encendido). */
    @SuppressLint("MissingPermission")
    fun parar(ctx: Context) {
        val ad = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        if (!tiene(ctx, Manifest.permission.BLUETOOTH_SCAN)) return
        val ok = runCatching { ad.bluetoothLeScanner?.stopScan(pendiente(ctx, ACCION_ESCANEO, 1)) }.isSuccess
        Rastro.i("Escaneo de fondo: quitado" + if (ok) "" else " (no se pudo)")
    }

    /** Actividad: entrar/salir de vehiculo y empezar a andar. */
    @SuppressLint("MissingPermission")
    fun iniciarActividad(ctx: Context) {
        if (!tiene(ctx, Manifest.permission.ACTIVITY_RECOGNITION)) return
        fun t(a: Int, tipo: Int) = ActivityTransition.Builder().setActivityType(a).setActivityTransition(tipo).build()
        val req = ActivityTransitionRequest(listOf(
            t(DetectedActivity.IN_VEHICLE, ActivityTransition.ACTIVITY_TRANSITION_ENTER),
            t(DetectedActivity.IN_VEHICLE, ActivityTransition.ACTIVITY_TRANSITION_EXIT),
            t(DetectedActivity.WALKING, ActivityTransition.ACTIVITY_TRANSITION_ENTER),
        ))
        val ok = runCatching { ActivityRecognition.getClient(ctx).requestActivityTransitionUpdates(req, pendiente(ctx, ACCION_ACTIVIDAD, 2)) }.isSuccess
        Rastro.i("Reconocimiento de actividad: ${if (ok) "en marcha" else "no arrancó"}")
    }

    /** v1.3: quita el reconocimiento de actividad (con los AirPods desconectados no se usa). */
    @SuppressLint("MissingPermission")
    fun pararActividad(ctx: Context) {
        Estado.get(ctx).actividadHasta = 0
        if (!tiene(ctx, Manifest.permission.ACTIVITY_RECOGNITION)) return
        val ok = runCatching { ActivityRecognition.getClient(ctx).removeActivityTransitionUpdates(pendiente(ctx, ACCION_ACTIVIDAD, 2)) }.isSuccess
        Rastro.i("Reconocimiento de actividad: parado" + if (ok) "" else " (no se pudo)")
    }

    /** Horas que sigue el reconocimiento de actividad tras desconectar con la caja en el vehículo (para «aquí aparcaste»). */
    const val ACTIVIDAD_TRAS_DESCONECTAR = 2 * 60 * 60 * 1000L

    /**
     * v1.3: al parar la vigilancia (AirPods desconectados). Todo se para, salvo una excepción: si la caja se quedó en el
     * vehículo, el reconocimiento de actividad sigue como mucho 2 h para saber cuándo te bajas y avisar «se quedó en el coche».
     */
    fun alDejarDeVigilar(ctx: Context) {
        val c = ctx.applicationContext
        val e = Estado.get(c)
        parar(c)
        if (Logica.seguirActividad(Vigia.activo, e.cajaEnVehiculo, e.actividadHasta, System.currentTimeMillis(), recienDesconectado = true)) {
            if (e.actividadHasta == 0L) e.actividadHasta = System.currentTimeMillis() + ACTIVIDAD_TRAS_DESCONECTAR
            Rastro.i("Reconocimiento de actividad: sigue un rato (la caja va en el vehículo)")
        } else pararActividad(c)
    }

    /** Tras un aviso de actividad con los AirPods desconectados: ¿hay que pararlo ya? */
    fun revisarActividad(ctx: Context) {
        val e = Estado.get(ctx)
        if (!Logica.seguirActividad(Vigia.activo, e.cajaEnVehiculo, e.actividadHasta, System.currentTimeMillis())) pararActividad(ctx)
    }

    /**
     * Al arrancar el móvil, al actualizar la app, al encender el Bluetooth o al abrir la app. Se puede llamar muchas veces.
     * v1.3: con los AirPods desconectados no queda nada en marcha (ni escaneo ni actividad); si están conectados, la vigilancia.
     */
    fun arrancarTodo(ctx: Context) {
        val c = ctx.applicationContext
        Widget.actualizar(c)
        Llamadas.restaurarTonoSiHaceFalta(c)
        buscarConectados(c) { d ->
            val e = Estado.get(c)
            if (d != null) { e.conectado = true; if (!Vigia.activo) Vigia.arrancar(c, d) }
            else {
                if (e.conectado) Rastro.i("Al arrancar: los AirPods no están conectados")
                e.conectado = false
                if (!Vigia.activo) { parar(c); revisarActividad(c) }
            }
        }
    }

    fun estaBluetoothEncendido(ctx: Context) = ctx.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
}
