package es.kalvo.airpods

/**
 * Lectura de los anuncios BLE de Apple «proximity pairing» (fabricante 0x004C, tipo 0x07).
 * v1.1: la interpretacion de los bits es la de CAPod (d4rken-org/capod, GPL-3.0):
 * `pods/core/apple/ble/devices/DualApplePods.kt` y su prueba con un anuncio real `AirPodsGen2Test.kt`.
 *
 * Bytes tras el id de fabricante (Android: ScanRecord.getManufacturerSpecificData(0x004C)):
 *  [0]=0x07 tipo  [1]=longitud (0x19 en los originales)  [2]=prefijo  [3..4]=modelo  [5]=estado
 *  [6]=pilas (dos nibbles)  [7]=banderas de carga (nibble alto) + pila de la caja (nibble bajo)  [8]=tapa  [9]=color  [10..]=cifrado
 * Estado [5] (CAPod):
 *  bit5 0x20 = el auricular que emite es el IZQUIERDO (si no, el derecho). Su pila va en el nibble BAJO de [6] y su carga en el bit 0 de las banderas.
 *  bit6 0x40 = el que emite esta en la caja; bit4 0x10 = un auricular en la caja (el otro); bit2 0x04 = los dos en la caja.
 *  bit1 0x02 / bit3 0x08 = en la oreja el principal (micrófono) / el secundario. Principal = el que emite, salvo si este esta en la caja.
 * Tapa [8]: bit3 0x08 = cerrada; solo es fiable si la emite un auricular que esta dentro de la caja (bit6) o estan los dos (bit2).
 * Lo de «dentro/fuera de la caja por auricular» no lo usa CAPod: aqui sale de los bits 6/4/2 (sin comprobar con AirPods reales).
 */
const val FABRICANTE_APPLE = 0x004C

data class Pods(
    val t: Long,
    val modelo: Int,
    val rssi: Int,
    /** 0..100, o -1 si no se sabe. */
    val izq: Int,
    val der: Int,
    val caja: Int,
    val izqCarga: Boolean,
    val derCarga: Boolean,
    val cajaCarga: Boolean,
    val izqEnCaja: Boolean,
    val derEnCaja: Boolean,
    val izqEnOreja: Boolean,
    val derEnOreja: Boolean,
    val tapaAbierta: Boolean,
    val invertido: Boolean,
    val hex: String,
    /** Que auricular lleva el microfono: 0 no se sabe, 1 izquierdo, 2 derecho. */
    val mic: Int = 0,
    /** Si [tapaAbierta] es un dato de verdad (solo lo da el anuncio BLE con un auricular dentro). */
    val tapaSabida: Boolean = true,
    /** De donde sale el dato: «BLE» (anuncio) o «AAP» (conexion directa con los AirPods). */
    val fuente: String = "BLE",
    /** v1.3: direccion Bluetooth del anuncio (cambia cada ~15 min salvo que el chip la resuelva). No se guarda. */
    val dir: String = "",
) {
    val todoEnCaja get() = izqEnCaja && derEnCaja
    val algunoFuera get() = !izqEnCaja || !derEnCaja
}

object Apple {
    fun nombreModelo(m: Int) = when (m) {
        0x0220 -> "AirPods (1.ª gen.)"
        0x0F20 -> "AirPods (2.ª gen.)"
        0x1320 -> "AirPods (3.ª gen.)"
        0x0E20 -> "AirPods Pro"
        0x1420 -> "AirPods Pro (2.ª gen.)"
        0x0A20 -> "AirPods Max"
        0 -> "AirPods"
        else -> "Modelo 0x%04X".format(m)
    }

    fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it.toInt() and 0xFF) }

    /** Nibble de pila: 0..10 = decenas, 15 = no se sabe, >10 = lleno (CAPod). */
    private fun pila(n: Int) = when { n == 15 -> -1; n > 10 -> 100; else -> n * 10 }

    /** Decodifica un anuncio; null si no es «proximity pairing» de AirPods. */
    fun decodificar(d: ByteArray, rssi: Int, t: Long, dir: String = ""): Pods? {
        if (d.size < 10 || (d[0].toInt() and 0xFF) != 0x07) return null
        fun u(i: Int) = d[i].toInt() and 0xFF
        fun bit(v: Int, n: Int) = (v shr n) and 1 == 1
        val modelo = (u(3) shl 8) or u(4)
        val estado = u(5)
        val pilas = u(6)
        val banderas = u(7) shr 4
        val cajaN = u(7) and 0x0F
        val tapa = u(8)

        val emiteIzq = bit(estado, 5)            // CAPod: primaryPod / !areValuesFlipped
        val invertido = !emiteIzq
        val esteEnCaja = bit(estado, 6)          // isThisPodInThecase
        val unoEnCaja = bit(estado, 4)           // isOnePodInCase
        val dosEnCaja = bit(estado, 2)           // areBothPodsInCase

        // Pilas y carga: el nibble bajo / bit 0 son del que emite.
        val izq = pila(if (invertido) pilas shr 4 else pilas and 0x0F)
        val der = pila(if (invertido) pilas and 0x0F else pilas shr 4)
        val izqCarga = if (invertido) bit(banderas, 1) else bit(banderas, 0)
        val derCarga = if (invertido) bit(banderas, 0) else bit(banderas, 1)

        // En la oreja (CAPod isLeftPodInEar): bit1 = principal, bit3 = secundario.
        val principalIzq = emiteIzq xor esteEnCaja
        val izqEnOreja = if (principalIzq) bit(estado, 1) else bit(estado, 3)
        val derEnOreja = if (principalIzq) bit(estado, 3) else bit(estado, 1)

        // Dentro de la caja, por auricular (propio, a partir de los bits de CAPod).
        val emisorEnCaja = esteEnCaja || dosEnCaja
        // bit4 sin bit6: lo emite el de fuera (CAPod: «a bit4-only frame comes from the out-of-case pod») -> el otro esta dentro.
        val otroEnCaja = dosEnCaja || (unoEnCaja && !esteEnCaja)
        val izqEnCaja = if (emiteIzq) emisorEnCaja else otroEnCaja
        val derEnCaja = if (emiteIzq) otroEnCaja else emisorEnCaja

        // Tapa (CAPod LidState.fromRaw): sin auricular dentro no hay tapa; fiable solo con bit6 o bit2.
        val tapaSabida = esteEnCaja || dosEnCaja
        val tapaAbierta = tapaSabida && !bit(tapa, 3)

        return Pods(
            t = t, modelo = modelo, rssi = rssi,
            izq = izq, der = der, caja = pila(cajaN),
            izqCarga = izqCarga, derCarga = derCarga, cajaCarga = bit(banderas, 2),
            izqEnCaja = izqEnCaja, derEnCaja = derEnCaja,
            izqEnOreja = izqEnOreja, derEnOreja = derEnOreja,
            tapaAbierta = tapaAbierta, invertido = invertido, hex = hex(d),
            mic = if (principalIzq) 1 else 2, tapaSabida = tapaSabida, fuente = "BLE", dir = dir,
        )
    }

    /** Texto de una linea para el diagnostico. */
    fun describir(p: Pods): String {
        fun b(v: Int) = if (v < 0) "?" else "$v%"
        fun f(c: Boolean, e: Boolean, o: Boolean, m: Boolean) = buildString {
            if (c) append(" carga"); append(if (e) " en caja" else " fuera"); if (o) append(" en oreja"); if (m) append(" mic")
        }
        val tapa = if (!p.tapaSabida) "?" else if (p.tapaAbierta) "abierta" else "cerrada"
        return "[${p.fuente}] ${nombreModelo(p.modelo)} | izq ${b(p.izq)}${f(p.izqCarga, p.izqEnCaja, p.izqEnOreja, p.mic == 1)} | " +
            "der ${b(p.der)}${f(p.derCarga, p.derEnCaja, p.derEnOreja, p.mic == 2)} | caja ${b(p.caja)}${if (p.cajaCarga) " carga" else ""} | " +
            "tapa $tapa"
    }
}
