package es.kalvo.airpods

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context

/**
 * v1.2: ajustes de los AirPods por la conexión directa (AAP): doble toque y nombre.
 * Los AirPods dicen sus ajustes solos al conectar (no hay «pregunta»: CAPod lo explica en `AapMessageType.CAPABILITIES_REQUEST`).
 */
object Ajustes {
    /** Nombres en llano de los ajustes que se conocen (disector de Wireshark `aacp_enums.lua`). */
    private val NOMBRES = mapOf(
        0x01 to "modo micrófono", 0x04 to "doble toque (básico)", 0x05 to "modo botones", 0x07 to "intervalo de toque",
        0x0A to "detección de oreja", 0x0C to "doble toque", 0x12 to "Oye Siri", 0x13 to "dictado", 0x14 to "toque simple",
        0x15 to "doble pulsación", 0x16 to "mantener pulsado", 0x17 to "velocidad doble pulsación", 0x1E to "contestar solo",
        0x20 to "conexión automática", 0x22 to "micrófono en llamada", 0x39 to "pulsaciones crudas",
    )

    fun describir(c: Aap.Control): String {
        val n = NOMBRES[c.id] ?: "ajuste 0x%02X".format(c.id)
        val extra = when (c.id) {
            Aap.CTRL_DOBLE_TOQUE, Aap.CTRL_DOBLE_TOQUE_BASICO -> Aap.leerDobleToque(c)?.let { (i, d) -> ": izq ${i?.texto ?: "?"} · der ${d?.texto ?: "?"}" } ?: ""
            Aap.CTRL_MODO_MIC -> ": " + modoMic(c.v(0))
            Aap.CTRL_OREJA -> ": " + when (c.v(0)) { 1 -> "activada"; 2 -> "desactivada"; else -> "?" }
            else -> ""
        }
        return "ajuste $n$extra"
    }

    fun modoMic(v: Int) = when (v) { 0 -> "automático"; 1 -> "siempre el derecho"; 2 -> "siempre el izquierdo"; else -> "?" }

    /** Llega un ajuste (hilo de la conexión). */
    fun alControl(ctx: Context, c: Aap.Control, hex: String) {
        AapConexion.controles[c.id] = hex
        val e = Estado.get(ctx)
        if (c.id == Aap.CTRL_DOBLE_TOQUE || c.id == Aap.CTRL_DOBLE_TOQUE_BASICO) {
            val (izq, der) = crudoDobleToque(c, e.dtAlReves)
            if (e.dtIzq != izq || e.dtDer != der || e.dtPedido) Db.get(ctx).anotar("Los AirPods dicen el doble toque: " + describir(c))
            e.dtIzq = izq; e.dtDer = der; e.dtT = System.currentTimeMillis(); e.dtPedido = false
        }
        Cambios.avisar()
    }

    /** Valores crudos (izq, der) del doble toque. */
    fun crudoDobleToque(c: Aap.Control, alReves: Boolean): Pair<Int, Int> = when (c.id) {
        Aap.CTRL_DOBLE_TOQUE -> if (!alReves) c.v(1) to c.v(0) else c.v(0) to c.v(1)
        else -> c.v(0) to c.v(0)
    }

    /** Cambia el doble toque. Devuelve si salió hacia los AirPods. */
    fun cambiarDobleToque(ctx: Context, izq: Aap.Toque, der: Aap.Toque): Boolean {
        val e = Estado.get(ctx)
        val ok = AapConexion.mandar(Aap.dobleToque(izq, der, e.dtAlReves), "doble toque: izq ${izq.texto} · der ${der.texto}")
        if (ok) {
            e.dtIzq = izq.valor; e.dtDer = der.valor; e.dtT = System.currentTimeMillis(); e.dtPedido = true
            Db.get(ctx).anotar("Doble toque cambiado: izq ${izq.texto} · der ${der.texto}")
            Cambios.avisar()
        }
        return ok
    }

    /**
     * Cambia el nombre en los AirPods (AAP) y, si Android deja, también el que enseña el móvil en Bluetooth (alias).
     * Devuelve un texto con lo que pasó.
     */
    @SuppressLint("MissingPermission")
    fun cambiarNombre(ctx: Context, nombre: String): String {
        val limpio = nombre.trim()
        val ok = runCatching { AapConexion.mandar(Aap.renombrar(limpio), "nombre nuevo") }.getOrDefault(false)
        if (!ok) return "No se pudo: los AirPods tienen que estar conectados (conexión directa «Lista»)."
        val e = Estado.get(ctx)
        e.nombre = limpio
        Db.get(ctx).anotar("Nombre cambiado en los AirPods")
        // El nombre del Bluetooth del móvil es otra cosa (lo guarda Android). Android 12+ solo deja cambiarlo a apps «asociadas».
        val alias = android.os.Build.VERSION.SDK_INT >= 31 && runCatching {
            val ad = ctx.getSystemService(BluetoothManager::class.java)?.adapter ?: return@runCatching false
            val dev = ad.bondedDevices.firstOrNull { it.address == e.direccion } ?: return@runCatching false
            dev.setAlias(limpio) == android.bluetooth.BluetoothStatusCodes.SUCCESS
        }.getOrDefault(false)
        Cambios.avisar()
        return if (alias) "Hecho. También cambiado en el Bluetooth del móvil."
        else "Hecho en los AirPods. En Ajustes > Bluetooth puede seguir el nombre viejo: cámbialo allí con la rueda de los AirPods."
    }
}
