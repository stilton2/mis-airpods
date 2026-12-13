package es.kalvo.airpods

/** Que tipo de sitio se guarda. [texto] es lo que se enseña. */
enum class Tipo(val texto: String) {
    CAJA_SACADA("La caja estaba aquí"),
    CAJA_GUARDADA("Guardaste los auriculares en la caja aquí"),
    APARCADO("Aquí aparcaste"),
    POD_IZQ("El auricular izquierdo se quedó aquí"),
    POD_DER("El auricular derecho se quedó aquí"),
    POD_AMBOS("Los dos auriculares se quedaron aquí"),
    DESCONEXION("Aquí se desconectaron del móvil"),
    ;

    /** Sitios donde de verdad puede estar la caja (para «Cómo llegar»). */
    val esCaja get() = this == CAJA_SACADA || this == CAJA_GUARDADA || this == APARCADO
}

data class Salida(
    val sitios: List<Tipo> = emptyList(),
    val cajaEnVehiculo: Boolean,
    /** «La caja de los AirPods se ha quedado en el coche». */
    val avisoCoche: Boolean = false,
)

/** Decisiones puras (sin Android) sobre donde esta la caja. */
object Logica {
    /** Antes de esto un dato se considera viejo para decidir (ms). */
    const val EDAD_MAX = 10 * 60 * 1000L

    /** De varios anuncios de la misma tanda, el de «nuestros» AirPods: el mas fuerte y lo bastante cerca. */
    fun elegirNuestros(l: List<Pods>, conectado: Boolean): Pods? {
        val umbral = if (conectado) -90 else -72
        return l.filter { it.rssi >= umbral }.maxByOrNull { it.rssi }
    }

    /** v1.3: a qué anuncios «nos pegamos» (dirección BLE del último elegido y cuándo se vio). */
    data class Pegado(val dir: String, val visto: Long, val rssi: Int = -100)
    data class Eleccion(val pods: Pods?, val pegado: Pegado?, val ajenos: Int)

    /** Tras este rato sin ver la dirección elegida (los AirPods la cambian cada ~15 min) se vuelve a elegir. */
    const val PEGADO_MAX = 2 * 60 * 1000L
    /** Señal mínima para elegir unos AirPods nuevos (puestos o en el bolsillo dan -40…-65). */
    const val UMBRAL_NUEVO = -70

    /**
     * v1.3: elige el anuncio de «nuestros» AirPods sin mezclar los de otros cerca (en una prueba salieron unos
     * AirPods Pro 2 USB-C 0x2420 y unos 0x2720 ajenos mezclados con los suyos). Como CAPod sin clave: solo el modelo
     * elegido ([modelo], 0 = cualquiera) y con señal suficiente. Además:
     *  1. Si el chip resuelve la dirección y coincide con la de los AirPods emparejados ([dirNuestra]), ese es seguro.
     *  2. Si no, se pega a la dirección del último elegido mientras se siga viendo (otros AirPods iguales cerca no cuelan).
     *  3. Sin pegado (o caducado), el más fuerte por encima de [UMBRAL_NUEVO].
     * [ajenos] = anuncios descartados por ser de otro modelo (para el diagnóstico).
     */
    fun elegir(l: List<Pods>, modelo: Int, dirNuestra: String, pegado: Pegado?, ahora: Long): Eleccion {
        val delModelo = if (modelo == 0) l else l.filter { it.modelo == modelo }
        val ajenos = l.size - delModelo.size
        if (delModelo.isEmpty()) return Eleccion(null, pegado, ajenos)
        if (dirNuestra.isNotEmpty()) delModelo.filter { it.dir.equals(dirNuestra, ignoreCase = true) }.maxByOrNull { it.rssi }?.let {
            return Eleccion(it, Pegado(it.dir, ahora, it.rssi), ajenos)
        }
        val vivo = pegado != null && pegado.dir.isNotEmpty() && ahora - pegado.visto < PEGADO_MAX
        val fuerte = delModelo.maxByOrNull { it.rssi }!!
        if (vivo) {
            val mismo = delModelo.filter { it.dir == pegado.dir }.maxByOrNull { it.rssi }
            // Si nos pegamos a unos ajenos al principio, unos mucho más cerca (15 dB más y muy fuertes) ganan.
            val cambia = fuerte.dir != pegado.dir && fuerte.rssi >= -60 && fuerte.rssi >= maxOf(pegado.rssi, mismo?.rssi ?: -100) + 15
            if (!cambia) return if (mismo != null) Eleccion(mismo, Pegado(mismo.dir, ahora, mismo.rssi), ajenos) else Eleccion(null, pegado, ajenos)
            return Eleccion(fuerte, Pegado(fuerte.dir, ahora, fuerte.rssi), ajenos)
        }
        if (fuerte.rssi < UMBRAL_NUEVO) return Eleccion(null, pegado, ajenos)
        return Eleccion(fuerte, if (fuerte.dir.isNotEmpty()) Pegado(fuerte.dir, ahora, fuerte.rssi) else null, ajenos)
    }

    /**
     * v1.3: ¿sigue el reconocimiento de actividad? Con los AirPods conectados ([vigilando]) sí. Desconectados, solo si la
     * caja va en el vehículo (para «se quedó en el coche») y como mucho hasta [hasta]; [recienDesconectado] = se acaba de
     * desconectar y aún no hay hora límite.
     */
    fun seguirActividad(vigilando: Boolean, cajaEnVehiculo: Boolean, hasta: Long, ahora: Long, recienDesconectado: Boolean = false): Boolean = when {
        vigilando -> true
        !cajaEnVehiculo -> false
        recienDesconectado && hasta == 0L -> true
        else -> hasta > ahora
    }

    /** Dos anuncios seguidos: sacar un auricular o guardarlos. [enVehiculo]: reconocimiento de actividad. */
    fun alCambiar(prev: Pods?, ahora: Pods, enVehiculo: Boolean, cajaEnVehiculo: Boolean): Salida {
        if (prev == null) return Salida(cajaEnVehiculo = cajaEnVehiculo)
        val sacado = (prev.izqEnCaja && !ahora.izqEnCaja) || (prev.derEnCaja && !ahora.derEnCaja)
        val guardado = ahora.todoEnCaja && prev.algunoFuera
        if (!sacado && !guardado) return Salida(cajaEnVehiculo = cajaEnVehiculo)
        // En vehiculo la caja viaja con el: el sitio sera donde aparques.
        if (enVehiculo) return Salida(cajaEnVehiculo = true)
        return Salida(listOf(if (sacado) Tipo.CAJA_SACADA else Tipo.CAJA_GUARDADA), cajaEnVehiculo = false)
    }

    /** Pasa de vehiculo a andar. [ultimo]: ultimo dato de los AirPods (puede ser null). */
    fun alAndar(cajaEnVehiculo: Boolean, ultimo: Pods?): Salida {
        if (!cajaEnVehiculo) return Salida(cajaEnVehiculo = false)
        // Aviso solo si al menos un auricular va fuera de la caja: si van los dos dentro, la caja la llevas encima.
        val aviso = ultimo != null && ultimo.algunoFuera
        return Salida(listOf(Tipo.APARCADO), cajaEnVehiculo = false, avisoCoche = aviso)
    }

    /** Se desconectan los AirPods del movil. */
    fun alDesconectar(ultimo: Pods?, ahora: Long): List<Tipo> {
        if (ultimo == null || ahora - ultimo.t > EDAD_MAX || ultimo.unico) return listOf(Tipo.DESCONEXION)
        val izqFuera = !ultimo.izqEnCaja
        val derFuera = !ultimo.derEnCaja
        return when {
            izqFuera && derFuera -> listOf(Tipo.POD_AMBOS)
            izqFuera -> listOf(Tipo.POD_IZQ)
            derFuera -> listOf(Tipo.POD_DER)
            else -> listOf(Tipo.DESCONEXION)
        }
    }
}

data class EstadoAvisos(val caja: Boolean = false, val izq: Boolean = false, val der: Boolean = false)

/** Avisos de bateria baja sin repetir: una vez por bajada; se rearma al subir de 30 %, cargar o (auricular) guardarlo. */
object AvisosBateria {
    const val UMBRAL = 20
    const val REARMAR = 30

    private fun baja(n: Int) = n in 0 until UMBRAL

    fun evaluar(p: Pods, e: EstadoAvisos): Pair<List<String>, EstadoAvisos> {
        val textos = mutableListOf<String>()
        var caja = e.caja; var izq = e.izq; var der = e.der
        if (p.caja >= REARMAR || p.cajaCarga) caja = false
        else if (baja(p.caja) && !caja) { caja = true; textos += "La caja de los AirPods tiene poca batería (${p.caja} %)" }
        val izqLlevado = !p.izqEnCaja
        if (p.izq >= REARMAR || p.izqCarga) izq = false
        if (izqLlevado && baja(p.izq) && !p.izqCarga && !izq) {
            izq = true
            textos += if (p.unico) "Los auriculares tienen poca batería (${p.izq} %)" else "El auricular izquierdo tiene poca batería (${p.izq} %)"
        }
        val derLlevado = !p.derEnCaja
        if (p.der >= REARMAR || p.derCarga) der = false
        if (derLlevado && baja(p.der) && !p.derCarga && !der) { der = true; textos += "El auricular derecho tiene poca batería (${p.der} %)" }
        return textos to EstadoAvisos(caja, izq, der)
    }
}

/** «hace 2 h» para un dato de hace [ms]. */
fun haceTexto(ms: Long): String {
    val m = ms / 60000
    return when {
        m < 2 -> "ahora"
        m < 60 -> "hace $m min"
        m < 60 * 24 -> "hace ${m / 60} h" + if (m % 60 >= 30 && m < 60 * 6) " y media" else ""
        else -> "hace ${m / 1440} d"
    }
}

/**
 * Estimaciones con los datos de Apple que usa CAPod (`PodModel.kt`: horas de música, carga por hora y cargas de la caja,
 * por modelo, ver [Modelo]) y el reparto de la carga en tramos (`DrainModel.ChargeBand`: hasta 80 % a ritmo completo,
 * 80–90 % a la mitad, 90–100 % al 30 %). v1.4: por modelo ([modelo] = código; por defecto AirPods 2.ª gen.).
 * Si el modelo no tiene esos datos (Beats, modelo sin saber), no hay estimación (null).
 */
object Estimacion {
    private const val AIRPODS_2 = 0x0F20

    /** Minutos de música que quedan con [pc] % (null si no se sabe). */
    fun minutosRestantes(pc: Int, modelo: Int = AIRPODS_2): Int? {
        val h = Apple.modelo(modelo)?.horas ?: return null
        return if (pc < 0) null else (pc / 100f * h * 60).toInt()
    }

    /** Minutos hasta el 100 % cargando desde [pc] %. */
    fun minutosHastaLleno(pc: Int, modelo: Int = AIRPODS_2): Int? {
        val porHora = Apple.modelo(modelo)?.cargaHora ?: return null
        if (pc < 0 || pc >= 100) return null
        val tramos = listOf(Triple(0f, 0.8f, 1f), Triple(0.8f, 0.9f, 0.5f), Triple(0.9f, 1f, 0.3f))
        var f = pc / 100f; var horas = 0f
        for ((desde, hasta, mult) in tramos) {
            if (f >= hasta) continue
            val ini = maxOf(f, desde)
            horas += (hasta - ini) / (porHora * mult)
            f = hasta
        }
        return Math.round(horas * 60)
    }

    /** «2h 10m», «45m» (como CAPod). */
    fun duracion(min: Int): String = if (min >= 60) "${min / 60}h ${min % 60}m" else "${min}m"

    /** La frase de las cargas que quedan en la caja (CAPod `caseCharges`; con AirPods 1/2 la cifra de Apple es un mínimo). */
    fun cargasCaja(pc: Int, modelo: Int = AIRPODS_2): String? {
        val m = Apple.modelo(modelo) ?: return null
        val cargas = m.cargasCaja ?: return null
        if (pc < 0) return null
        if (pc == 0) return "La caja está vacía, no quedan cargas para tus auriculares"
        val n = kotlin.math.floor(cargas * pc / 100f).toInt()
        val pre = if (m.cargasMinimo) "Al menos " else "Unas "
        return when {
            n < 1 -> "No está claro cuántas cargas completas quedan para ambos auriculares"
            n == 1 -> "${pre}1 carga completa más para ambos auriculares"
            else -> "$pre$n cargas completas más para ambos auriculares"
        }
    }
}

/**
 * v1.4: aprender solo el modelo de «tus» AirPods. Un anuncio cuenta si es de un modelo conocido, muy fuerte (señal ≥ [SENAL],
 * a un palmo del móvil) y con la tapa abierta o un auricular puesto, y solo con unos AirPods conectados al móvil. Hacen falta
 * [VECES] votos seguidos del mismo modelo, separados al menos [SEPARACION] y sin pasar [CADUCA] entre uno y otro. Si en la
 * misma tanda hay dos modelos distintos que cumplen, no se sabe cuál es el tuyo: se empieza de cero.
 */
object Aprender {
    const val SENAL = -55
    const val VECES = 3
    const val SEPARACION = 3_000L
    const val CADUCA = 2 * 60_000L

    data class Votos(val modelo: Int = 0, val veces: Int = 0, val ultimo: Long = 0)
    /** [aprendido] = código del modelo si ya se sabe (0 si aún no). */
    data class Paso(val votos: Votos, val aprendido: Int = 0)

    fun cuenta(p: Pods): Boolean = Apple.modelo(p.modelo) != null && p.rssi >= SENAL &&
        (p.unico || (p.tapaSabida && p.tapaAbierta) || p.izqEnOreja || p.derEnOreja)

    fun paso(lista: List<Pods>, conectado: Boolean, v: Votos, ahora: Long): Paso {
        if (!conectado) return Paso(v)
        val modelos = lista.filter(::cuenta).map { it.modelo }.distinct()
        if (modelos.isEmpty()) return Paso(v)
        if (modelos.size > 1) return Paso(Votos())
        val m = modelos[0]
        val nv = when {
            v.modelo != m || ahora - v.ultimo > CADUCA -> Votos(m, 1, ahora)
            ahora - v.ultimo < SEPARACION -> v
            else -> Votos(m, v.veces + 1, ahora)
        }
        return if (nv.veces >= VECES) Paso(Votos(), m) else Paso(nv)
    }
}
