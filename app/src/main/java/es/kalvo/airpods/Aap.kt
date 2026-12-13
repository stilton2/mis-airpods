package es.kalvo.airpods

/**
 * Protocolo AAP de Apple (también «AACP») por L2CAP PSM 0x1001 sobre la conexión Bluetooth clásica: lo que usa CAPod cuando
 * los AirPods están conectados al móvil. Adaptado de CAPod (d4rken-org/capod, GPL-3.0):
 *  - paquetes de salida: `pods/core/apple/aap/protocol/DefaultAapDeviceProfile.kt` (encodeHandshake, encodeNotificationEnable, encodeInitExt)
 *  - trama: `pods/core/apple/aap/protocol/AapPacket.kt` (tipo LE16 en [0..1], servicio LE16 en [2..3], mensaje = tipo 0x0004 con orden LE16 en [4..5])
 *  - batería 0x04, oreja 0x06, auricular principal 0x08: `DefaultAapDeviceProfile.decodeBattery/decodeSetting`, `AapPodState.kt`.
 * Aquí solo bytes: sin Bluetooth, para poder probarlo en el portátil.
 */
object Aap {
    const val PSM = 0x1001

    /** Abre la sesión (Connect). */
    val SALUDO = bytes(0x00, 0x00, 0x04, 0x00, 0x01, 0x00, 0x02, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)

    /** Pide que los AirPods manden solos batería, oreja, etc. (Set Notification Filter, dos veces como CAPod). */
    val NOTIFICACIONES = listOf(
        bytes(0x04, 0x00, 0x04, 0x00, 0x0F, 0x00, 0xFF, 0xFF, 0xEF, 0xFF),
        bytes(0x04, 0x00, 0x04, 0x00, 0x0F, 0x00, 0xFF, 0xFF, 0xFF, 0xFF),
    )

    /** InitExt: los modelos nuevos lo usan, los viejos lo ignoran (CAPod lo manda siempre). */
    val INIT_EXT = bytes(0x04, 0x00, 0x04, 0x00, 0x4D, 0x00, 0xD7, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)

    const val MSG_BATERIA = 0x0004
    const val MSG_OREJA = 0x0006
    const val MSG_PRINCIPAL = 0x0008
    /** v1.2: ajustes (control): `[id][valor1][valor2][valor3][valor4]` (disector de Wireshark `aacp_parse_control.lua`, CAPod). */
    const val MSG_CONTROL = 0x0009
    /** v1.2: pulsación cruda `[tipo 05/06/07/08][1 izq | 2 der]`, solo si el móvil la «reclama» con el ajuste 0x39 (CAPod `decodeStemPress`). */
    const val MSG_PULSACION = 0x0019
    /** v1.2: renombrar `[01][largo LE16][nombre UTF-8]` (CAPod `buildRenameMessage`, verificado en Pro 2). */
    const val MSG_NOMBRE = 0x001A
    /** v1.2: información del aparato: tras una cabecera binaria, textos separados por 0: nombre, modelo, fabricante, serie… (CAPod). */
    const val MSG_INFO = 0x001D

    /** Ids de ajuste (byte 0 del mensaje 0x09). Nombres del disector de Wireshark (`aacp_enums.lua`). */
    const val CTRL_MODO_MIC = 0x01
    const val CTRL_DOBLE_TOQUE_BASICO = 0x04
    const val CTRL_DOBLE_TOQUE = 0x0C
    const val CTRL_OREJA = 0x0A
    const val CTRL_PULSACIONES = 0x39

    /**
     * Qué hace el doble toque. Valores del disector de Wireshark (`aacp_enums.lua` `button_mode`): 1 Siri, 2 Play/Pause,
     * 3 Next, 4 Previous, 0x7F Off. Son justo las opciones de los AirPods 1 y 2 en el iPhone. **Sin comprobar** en unos AirPods 2:
     * la app enseña lo que digan los AirPods y el Diagnóstico guarda los bytes crudos.
     */
    enum class Toque(val valor: Int, val texto: String) {
        ASISTENTE(0x01, "Asistente de voz"),
        PAUSA(0x02, "Reproducir o pausar"),
        SIGUIENTE(0x03, "Siguiente canción"),
        ANTERIOR(0x04, "Canción anterior"),
        NADA(0x7F, "Nada"),
        ;
        companion object { fun de(v: Int): Toque? = entries.firstOrNull { it.valor == v } }
    }

    /** Un ajuste recibido: su id y los bytes que lo siguen. */
    class Control(val id: Int, val valores: IntArray) {
        fun v(i: Int) = valores.getOrElse(i) { -1 }
    }

    /** Una pulsación cruda: [doble] si es doble toque; [auricular] 1 izq, 2 der. */
    data class Pulsacion(val tipo: Int, val auricular: Int) { val doble get() = tipo == 0x06 }

    enum class Sitio { OREJA, FUERA, CAJA, DESCONOCIDO }

    data class Pila(val porcentaje: Int, val carga: Int) {
        /** 0x01 cargando, 0x05 cargando con carga optimizada (CAPod ChargingState). */
        val cargando get() = carga == 0x01 || carga == 0x05
        /** 0x04: no conectado (la caja cuando los dos auriculares están fuera). */
        val desconectado get() = carga == 0x04
    }

    /** Lo que trae un paquete. Cada campo es null si el paquete no lo trae. */
    data class Dato(
        val tipoPaquete: Int,
        val mensaje: Int? = null,
        val izq: Pila? = null, val der: Pila? = null, val caja: Pila? = null,
        /** Oreja: sitio del principal y del secundario. */
        val principal: Sitio? = null, val secundario: Sitio? = null,
        /** Auricular principal (micrófono): 1 izquierdo, 2 derecho. */
        val principalEs: Int? = null,
        /** Respuesta al saludo: 0 = aceptado. */
        val estadoSaludo: Int? = null,
        /** v1.2: un ajuste (mensaje 0x09). */
        val control: Control? = null,
        /** v1.2: una pulsación cruda (mensaje 0x19). */
        val pulsacion: Pulsacion? = null,
        /** v1.2: el nombre que tienen guardado los AirPods (mensaje 0x1D). */
        val nombre: String? = null,
    )

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
    private fun le16(d: ByteArray, i: Int) = (d[i].toInt() and 0xFF) or ((d[i + 1].toInt() and 0xFF) shl 8)

    /** Lee una trama (L2CAP de paquetes: cada read() es una trama entera). null si es demasiado corta. */
    fun leer(d: ByteArray): Dato? {
        if (d.size < 4) return null
        val tipo = le16(d, 0)
        if (tipo == 0x0001) return Dato(tipo, estadoSaludo = if (d.size >= 6) le16(d, 4) else null)
        if (tipo != 0x0004 || d.size < 6) return Dato(tipo)
        val msg = le16(d, 4)
        val p = d.copyOfRange(6, d.size)
        fun u(i: Int) = p[i].toInt() and 0xFF
        return when (msg) {
            MSG_BATERIA -> {
                if (p.isEmpty()) return Dato(tipo, msg)
                var izq: Pila? = null; var der: Pila? = null; var caja: Pila? = null
                var o = 1
                repeat(u(0)) {
                    if (o + 5 > p.size) return@repeat
                    val t = u(o); val pc = u(o + 2); val c = u(o + 3)
                    o += 5
                    // >100 no es un porcentaje: 127 lectura falsa al cerrar la caja, 255 desconectado (CAPod).
                    if (pc > 100) return@repeat
                    when (t) { 0x04 -> izq = Pila(pc, c); 0x02 -> der = Pila(pc, c); 0x08 -> caja = Pila(pc, c) }
                }
                Dato(tipo, msg, izq = izq, der = der, caja = caja)
            }
            MSG_OREJA -> if (p.size < 2) Dato(tipo, msg) else Dato(tipo, msg, principal = sitio(u(0)), secundario = sitio(u(1)))
            MSG_PRINCIPAL -> {
                if (p.size < 4 || u(1) != 0) return Dato(tipo, msg)
                Dato(tipo, msg, principalEs = when (u(0)) { 1 -> 1; 2 -> 2; else -> null })
            }
            MSG_CONTROL -> if (p.isEmpty()) Dato(tipo, msg) else Dato(tipo, msg, control = Control(u(0), IntArray(p.size - 1) { u(it + 1) }))
            MSG_PULSACION -> if (p.size < 2) Dato(tipo, msg) else Dato(tipo, msg, pulsacion = Pulsacion(u(0), u(1)))
            MSG_INFO -> Dato(tipo, msg, nombre = nombreDeInfo(p))
            else -> Dato(tipo, msg)
        }
    }

    /**
     * Nombre en el mensaje de información: se salta la cabecera binaria hasta el primer carácter imprimible y lee hasta el 0
     * (lo mismo que CAPod `skipBinaryHeader` + primer segmento). null si no hay texto.
     */
    fun nombreDeInfo(p: ByteArray): String? {
        var i = 0
        while (i < p.size && (p[i].toInt() and 0xFF) !in 0x20..0x7E) i++
        if (i >= p.size) return null
        var f = i
        while (f < p.size && p[f] != 0.toByte()) f++
        return String(p, i, f - i, Charsets.UTF_8).takeIf { it.isNotBlank() }
    }

    // ---------- v1.2: lo que manda el móvil ----------

    /** Cambiar un ajuste: `04 00 04 00 09 00 [id] [v1] [v2] 00 00` (CAPod `buildSettingsMessage`, con un segundo valor). */
    fun ajuste(id: Int, v1: Int, v2: Int = 0) = bytes(0x04, 0x00, 0x04, 0x00, 0x09, 0x00, id and 0xFF, v1 and 0xFF, v2 and 0xFF, 0x00, 0x00)

    /**
     * Doble toque por auricular (ajuste 0x0C «Double Tap Mode»). El orden de los dos bytes no está publicado; se usa el del
     * ajuste parecido 0x16 «Click and Hold» de LibrePods (`docs/control_commands.md`: primer byte = derecho, segundo = izquierdo).
     * [alReves] lo cambia si en los AirPods de verdad sale al revés (interruptor en Diagnóstico).
     */
    fun dobleToque(izq: Toque, der: Toque, alReves: Boolean = false): ByteArray =
        if (!alReves) ajuste(CTRL_DOBLE_TOQUE, der.valor, izq.valor) else ajuste(CTRL_DOBLE_TOQUE, izq.valor, der.valor)

    /** Lee el doble toque de un ajuste recibido: (izquierdo, derecho). El básico 0x04 vale para los dos. null si no es eso. */
    fun leerDobleToque(c: Control, alReves: Boolean = false): Pair<Toque?, Toque?>? = when (c.id) {
        CTRL_DOBLE_TOQUE -> if (!alReves) Toque.de(c.v(1)) to Toque.de(c.v(0)) else Toque.de(c.v(0)) to Toque.de(c.v(1))
        CTRL_DOBLE_TOQUE_BASICO -> Toque.de(c.v(0)).let { it to it }
        else -> null
    }

    /** Nombre nuevo: `04 00 04 00 1A 00 01 [largo LE16] [UTF-8]` (CAPod, LibrePods). Máximo 127 bytes. */
    fun renombrar(nombre: String): ByteArray {
        val b = nombre.trim().toByteArray(Charsets.UTF_8)
        require(b.isNotEmpty() && b.size <= 127) { "Nombre vacío o demasiado largo" }
        return bytes(0x04, 0x00, 0x04, 0x00, 0x1A, 0x00, 0x01, b.size and 0xFF, (b.size shr 8) and 0xFF) + b
    }

    /**
     * Reclamar pulsaciones (ajuste 0x39 «Raw Gestures Config»): máscara 0x01 simple, 0x02 doble, 0x04 triple, 0x08 larga.
     * Lo reclamado deja de hacer su acción normal y llega como mensaje 0x19 con el auricular. CAPod lo usa en modelos con tallo;
     * en AirPods 2 no se sabe si existe: si no, lo ignoran.
     */
    fun reclamarPulsaciones(mascara: Int) = ajuste(CTRL_PULSACIONES, mascara and 0x0F)

    private fun sitio(v: Int) = when (v) { 0 -> Sitio.OREJA; 1 -> Sitio.FUERA; 2 -> Sitio.CAJA; else -> Sitio.DESCONOCIDO }

    /**
     * Mezcla un dato AAP con el último estado conocido. [principalEs] = quién es el principal (si se sabe).
     * Lo que el paquete no trae se queda como estaba. La tapa no la da AAP: se conserva la del último anuncio.
     */
    fun aplicar(prev: Pods?, d: Dato, principalEs: Int, t: Long): Pods? {
        val base = prev ?: Pods(t, 0x0F20, 0, -1, -1, -1, false, false, false, true, true, false, false, false, false, "", tapaSabida = false)
        var p = base.copy(t = t, fuente = "AAP", hex = "")
        var cambia = false
        d.izq?.let { p = p.copy(izq = it.porcentaje, izqCarga = it.cargando); cambia = true }
        d.der?.let { p = p.copy(der = it.porcentaje, derCarga = it.cargando); cambia = true }
        d.caja?.let {
            // Con la caja «desconectada» (auriculares fuera) el % no vale: se queda el último.
            p = if (it.desconectado) p.copy(cajaCarga = false) else p.copy(caja = it.porcentaje, cajaCarga = it.cargando)
            cambia = true
        }
        if (d.principal != null && d.secundario != null) {
            // v1.3: quién es el principal: el que dicen los AirPods (0x08); si aún no lo han dicho, el micrófono del último
            // anuncio BLE (CAPod: el principal es el del micrófono); y si tampoco, el izquierdo. Antes se suponía siempre el
            // izquierdo y, con solo el derecho puesto, salía al revés.
            val izqEsPrincipal = Aap.principalIzquierdo(principalEs, d.principalEs, prev?.mic ?: 0)
            val si = if (izqEsPrincipal) d.principal else d.secundario
            val sd = if (izqEsPrincipal) d.secundario else d.principal
            p = p.copy(
                izqEnCaja = si == Sitio.CAJA, derEnCaja = sd == Sitio.CAJA,
                izqEnOreja = si == Sitio.OREJA, derEnOreja = sd == Sitio.OREJA,
            )
            cambia = true
        }
        if (d.principalEs != null) { p = p.copy(mic = d.principalEs); cambia = true }
        return if (cambia) p else null
    }

    /** v1.3: ¿el auricular principal es el izquierdo? Por orden: lo que dice la sesión, el mismo paquete, el micrófono del último dato. */
    fun principalIzquierdo(principalSesion: Int, principalPaquete: Int?, micPrevio: Int): Boolean = when {
        principalSesion == 1 || principalSesion == 2 -> principalSesion == 1
        principalPaquete == 1 || principalPaquete == 2 -> principalPaquete == 1
        micPrevio == 1 || micPrevio == 2 -> micPrevio == 1
        else -> true
    }

    fun hex(b: ByteArray) = b.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
}
