package es.kalvo.airpods

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import es.kalvo.airpods.l2cap.Socket
import java.io.IOException

/**
 * Conexión AAP con los AirPods (L2CAP PSM 0x1001) mientras están conectados al móvil. Misma secuencia que CAPod
 * (`pods/core/apple/aap/engine/AapConnection.kt` + `monitor/core/aap/AapAutoConnect.kt`):
 * socket → conectar (5 s máx.) → saludo → filtro de notificaciones ×2 → InitExt → leer tramas.
 * «Listo» = primer mensaje que no sea de ajustes tras el saludo (CAPod AapSessionEngine). Si no llega en 10 s, se corta.
 * Reintentos tras fallo: 3, 3, 3, 5, 5, 10, 10 s mientras siga la conexión Bluetooth (CAPod RETRY_DELAYS).
 * Corre en hilos propios dentro del servicio [Vigia]. Lo que se ve en el Diagnóstico vive aquí (memoria, no se guarda).
 */
@SuppressLint("MissingPermission")
object AapConexion {
    class Paquete(val t: Long, val sale: Boolean, val hex: String, val texto: String)

    @Volatile var estado = "Sin conectar"; private set
    @Volatile var via = ""; private set
    @Volatile var desde = 0L; private set
    @Volatile var ultimoError = ""; private set
    @Volatile var recibidos = 0; private set
    /** Quién es el auricular principal según los AirPods (1 izq, 2 der, 0 no se sabe). */
    @Volatile var principalEs = 0; private set

    /** v1.2: últimos ajustes que dijeron los AirPods (id → bytes), para el Diagnóstico. En memoria. */
    val controles = java.util.concurrent.ConcurrentHashMap<Int, String>()

    private val lista = ArrayDeque<Paquete>()
    fun paquetes(): List<Paquete> = synchronized(lista) { lista.toList() }

    private fun apuntar(sale: Boolean, b: ByteArray, texto: String) = synchronized(lista) {
        lista.addFirst(Paquete(System.currentTimeMillis(), sale, Aap.hex(b), texto))
        while (lista.size > 60) lista.removeLast()
        Cambios.avisar()
    }

    private fun poner(e: String) { estado = e; desde = System.currentTimeMillis(); Cambios.avisar() }

    private var hilo: Thread? = null
    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var parar = false

    private val ESPERAS = longArrayOf(3_000, 3_000, 3_000, 5_000, 5_000, 10_000, 10_000)

    /**
     * v1.3: ¿a este móvil le falta el arreglo de Bluetooth que hace falta para la conexión directa? (lo vimos fallar siempre
     * con esta misma versión del sistema). CAPod lo explica en su `docs/compatibility.md`: Android solo admite esta conexión
     * desde un arreglo de Google de marzo de 2026; en Samsung llega con One UI 9 (Android 17). Con One UI 8 no hay forma sin root.
     */
    fun sinSoporte(ctx: Context): Boolean = Estado.get(ctx).aapSinSoporte == Build.FINGERPRINT

    /** [espera]: ms antes del primer intento (al conectar, para que el móvil acabe de montar el audio, como CAPod). */
    @Synchronized fun iniciar(ctx: Context, dev: BluetoothDevice, espera: Long = 0) {
        if (hilo?.isAlive == true) return
        // v1.2: se recuerda la dirección para reconocerlos aunque se les cambie el nombre.
        val e = Estado.get(ctx)
        runCatching { e.direccion = dev.address; if (e.nombre.isEmpty()) dev.name?.let { e.nombre = it } }
        parar = false
        val app = ctx.applicationContext
        hilo = Thread({
            if (espera > 0) try { Thread.sleep(espera) } catch (_: InterruptedException) { return@Thread }
            bucle(app, dev)
        }, "AAP").apply { isDaemon = true; start() }
    }

    @Synchronized fun detener() {
        parar = true
        runCatching { socket?.close() }
        hilo?.interrupt(); hilo = null
        poner("Sin conectar")
    }

    /**
     * v1.2: manda un paquete con la sesión lista (ajustes, nombre, reclamar pulsaciones). Devuelve si salió.
     * Se escribe desde otro hilo que el de lectura (el socket lo permite); se ordena con un candado.
     */
    fun mandar(b: ByteArray, texto: String): Boolean {
        val s = socket ?: return false
        if (estado != "Listo") return false
        return runCatching {
            synchronized(escritura) { s.outputStream.write(b); s.outputStream.flush() }
            apuntar(true, b, texto); true
        }.getOrElse { ultimoError = "Al mandar: ${it.message ?: it.javaClass.simpleName}"; false }
    }
    private val escritura = Any()

    private fun bucle(ctx: Context, dev: BluetoothDevice) {
        val db = Db.get(ctx)
        val e = Estado.get(ctx)
        // v1.3: si ya sabemos que este móvil no puede (misma versión del sistema), un solo intento por conexión: no gasta
        // y, si un día funciona, se nota solo. Con otra versión del sistema, todos los reintentos.
        val sabidoSinSoporte = sinSoporte(ctx)
        val maxIntentos = if (sabidoSinSoporte) 1 else ESPERAS.size + 1
        var intento = 0
        var fallosAlConectar = 0
        var algunaLista = false
        Rastro.i("AAP: empiezo (Android ${Build.VERSION.SDK_INT}, ${if (sabidoSinSoporte) "ya visto sin soporte: 1 intento" else "hasta $maxIntentos intentos"})")
        while (!parar) {
            val n = intento + 1
            val t0 = System.currentTimeMillis()
            Rastro.i("AAP: intento $n")
            val r = runCatching { sesion(ctx, dev) }
            val ms = System.currentTimeMillis() - t0
            val listo = r.getOrElse { ex ->
                ultimoError = "${ex.javaClass.simpleName}: ${ex.message ?: ""}".trim()
                if (fase == "conectar") fallosAlConectar++
                Rastro.w("AAP: intento $n falló al $fase tras $ms ms: ${Rastro.cadena(ex)}")
                poner("Falló: $ultimoError")
                db.anotar("AAP: falló al $fase tras ${ms / 100 / 10.0} s ($ultimoError)")
                false
            }
            if (r.isSuccess) Rastro.i("AAP: sesión $n acabada tras $ms ms (${if (listo) "llegó a Listo" else "sin llegar a Listo"}): $ultimoError")
            if (parar) break
            if (listo) { intento = 0; algunaLista = true; if (e.aapSinSoporte.isNotEmpty()) e.aapSinSoporte = "" }
            else intento++
            if (intento >= maxIntentos) {
                db.anotar("AAP: sin conexión tras $intento intentos")
                // Todos fallaron ya al abrir la conexión (no en el saludo): es el sistema, no los AirPods.
                if (!algunaLista && fallosAlConectar >= intento && !sabidoSinSoporte && Build.VERSION.SDK_INT < 37) {
                    e.aapSinSoporte = Build.FINGERPRINT
                    db.anotar("AAP: este móvil no deja la conexión directa (falta el arreglo de Bluetooth de Android 17). Lo vuelvo a probar una vez en cada conexión")
                }
                break
            }
            try { Thread.sleep(ESPERAS[(intento - 1).coerceIn(0, ESPERAS.size - 1)]) } catch (_: InterruptedException) { break }
            if (!Estado.get(ctx).conectado) { Rastro.i("AAP: los AirPods ya no están conectados, dejo de intentar"); break }
        }
        if (!parar) poner(if (sinSoporte(ctx)) "No disponible en este móvil" else "Sin conectar")
    }

    /** En qué paso va la sesión (para saber dónde falla): «crear», «conectar», «saludar», «leer». */
    @Volatile private var fase = ""

    /** Una sesión entera. Devuelve si llegó a «listo». */
    private fun sesion(ctx: Context, dev: BluetoothDevice): Boolean {
        poner("Conectando")
        principalEs = 0
        fase = "crear"
        val s = Socket.crear(dev, Aap.PSM) { via = it }
        socket = s
        fase = "conectar"
        Rastro.i("AAP: socket creado por $via, conectando al PSM 0x1001")
        // Conectar con tope de 5 s (CAPod DEFAULT_CONNECT_TIMEOUT).
        val vigilante = Thread {
            try { Thread.sleep(5_000); if (!s.isConnected) runCatching { s.close() } } catch (_: InterruptedException) { }
        }.apply { isDaemon = true; start() }
        try { s.connect() } finally { vigilante.interrupt() }
        if (parar) { runCatching { s.close() }; return false }

        fase = "saludar"
        poner("Negociando")
        Rastro.i("AAP: socket conectado, mando el saludo")
        val sal = s.outputStream
        fun mandar(b: ByteArray, texto: String) { synchronized(escritura) { sal.write(b); sal.flush() }; apuntar(true, b, texto) }
        mandar(Aap.SALUDO, "saludo")
        Aap.NOTIFICACIONES.forEach { mandar(it, "pedir notificaciones") }
        mandar(Aap.INIT_EXT, "InitExt")

        var listo = false
        // Si en 10 s no contesta, se corta para reintentar (CAPod DEFAULT_HANDSHAKE_TIMEOUT).
        val espera = Thread {
            try { Thread.sleep(10_000); if (estado == "Negociando") runCatching { s.close() } } catch (_: InterruptedException) { }
        }.apply { isDaemon = true; start() }

        val buf = ByteArray(2048)
        fase = "leer"
        try {
            val ent = s.inputStream
            while (!parar) {
                val n = ent.read(buf)
                if (n < 0) { ultimoError = "Los AirPods cerraron la conexión"; break }
                val raw = buf.copyOf(n)
                recibidos++
                val d = Aap.leer(raw)
                val txt = describir(d)
                apuntar(false, raw, txt)
                // Resumen al logcat: los primeros 20 paquetes de cada sesión y luego uno de cada 20.
                if (recibidos <= 20 || recibidos % 20 == 0) Rastro.i("AAP ← #$recibidos ${raw.size} B: $txt")
                if (d == null) continue
                if (d.tipoPaquete == 0x0001 && d.estadoSaludo != null && d.estadoSaludo != 0) {
                    ultimoError = "Saludo rechazado (0x%04X)".format(d.estadoSaludo); break
                }
                if (!listo && d.tipoPaquete == 0x0004 && d.mensaje != 0x0009) {
                    listo = true; poner("Listo")
                    Rastro.i("AAP: Listo (vía $via)")
                    Db.get(ctx).anotar("AAP: conectado y leyendo (${via})")
                    Botones.alConectarAap(ctx)
                }
                d.principalEs?.let { principalEs = it }
                d.control?.let { Ajustes.alControl(ctx, it, Aap.hex(raw)) }
                d.nombre?.let { if (it != Estado.get(ctx).nombre) { Estado.get(ctx).nombre = it; Cambios.avisar() } }
                d.pulsacion?.let { Botones.alPulsacion(ctx, it) }
                Motor.datoAap(ctx, d, principalEs)
            }
        } catch (e: IOException) {
            if (!parar) { ultimoError = "Lectura: ${e.message ?: e.javaClass.simpleName}"; Rastro.w("AAP: lectura cortada: ${Rastro.cadena(e)}") }
        } finally {
            espera.interrupt()
            runCatching { s.close() }
            socket = null
        }
        if (!parar) poner(if (listo) "Cortada" else "Falló: $ultimoError")
        return listo
    }

    private fun describir(d: Aap.Dato?): String {
        if (d == null) return "trama corta"
        if (d.tipoPaquete == 0x0001) return "respuesta al saludo" + (d.estadoSaludo?.let { if (it == 0) " (aceptado)" else " (rechazado)" } ?: "")
        if (d.tipoPaquete != 0x0004) return "paquete tipo 0x%04X".format(d.tipoPaquete)
        fun p(x: Aap.Pila?) = x?.let { "${it.porcentaje}%" + if (it.cargando) " carga" else if (it.desconectado) " (sin dato)" else "" } ?: "–"
        return when (d.mensaje) {
            Aap.MSG_BATERIA -> "batería: izq ${p(d.izq)} · der ${p(d.der)} · caja ${p(d.caja)}"
            Aap.MSG_OREJA -> "oreja: principal ${d.principal} · secundario ${d.secundario}"
            Aap.MSG_PRINCIPAL -> "micrófono: " + when (d.principalEs) { 1 -> "izquierdo"; 2 -> "derecho"; else -> "?" }
            Aap.MSG_CONTROL -> d.control?.let { Ajustes.describir(it) } ?: "ajuste vacío"
            Aap.MSG_PULSACION -> d.pulsacion?.let { "pulsación " + (if (it.doble) "doble" else "tipo 0x%02X".format(it.tipo)) + " en el " + (if (it.auricular == 1) "izquierdo" else "derecho") } ?: "pulsación"
            Aap.MSG_INFO -> "información" + (d.nombre?.let { " (nombre recibido)" } ?: "")
            else -> "mensaje 0x%04X".format(d.mensaje ?: 0)
        }
    }
}
