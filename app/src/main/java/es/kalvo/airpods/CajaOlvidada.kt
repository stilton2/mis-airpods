package es.kalvo.airpods

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * v1.2: aviso «te dejas la caja» en cualquier sitio (no solo en el coche).
 * La caja no emite nada con la tapa cerrada, así que se decide con el último sitio conocido de la caja (al sacar o guardar
 * un auricular, o al ver la caja abierta cerca) y la ubicación del móvil mientras llevas un auricular puesto:
 *  - la caja quedó a más de [DISTANCIA] m (descontando el error del GPS) y
 *  - sigues lejos al menos [CONFIRMAR] (dos posiciones seguidas: te estás yendo, no es un salto del GPS),
 *  - una sola vez por cada sitio de la caja (sin avisos repetidos),
 *  - nunca yendo en vehículo (eso lo cubre «se quedó en el coche») ni con los dos auriculares en la caja.
 * En casa no salta: te mueves a menos de 100 m. Con GPS malo (> [PRECISION_MAX] m) no decide.
 * Lo que no puede saber: si llevas la caja cerrada en el bolsillo. Por eso avisa una sola vez y con «¿llevas la caja?».
 */
object CajaOlvidada {
    const val DISTANCIA = 100.0
    const val CONFIRMAR = 60_000L
    const val PRECISION_MAX = 50f

    data class Caja(val t: Long, val lat: Double, val lon: Double, val precision: Float)

    data class Entrada(
        val caja: Caja?,
        val pos: Pos?,
        val ahora: Long,
        val conectado: Boolean,
        val algunoEnOreja: Boolean,
        val todoEnCaja: Boolean,
        val enVehiculo: Boolean,
        val cajaEnVehiculo: Boolean,
        /** Sitio de la caja (su hora) del que ya se avisó. */
        val avisadoPara: Long,
        /** Desde cuándo se está lejos (0 = no lo está). */
        val lejosDesde: Long,
    )

    data class Salida(val aviso: Boolean, val lejosDesde: Long, val avisadoPara: Long, val metros: Int = 0)

    fun evaluar(e: Entrada): Salida {
        val nada = Salida(false, 0, e.avisadoPara)
        val c = e.caja ?: return nada
        val p = e.pos ?: return nada.copy(lejosDesde = e.lejosDesde)
        if (!e.conectado || !e.algunoEnOreja || e.todoEnCaja) return nada
        if (e.enVehiculo || e.cajaEnVehiculo) return nada
        if (e.avisadoPara == c.t) return nada
        if (p.precision > PRECISION_MAX) return nada.copy(lejosDesde = e.lejosDesde)
        val d = metros(c.lat, c.lon, p.lat, p.lon)
        val margen = p.precision + c.precision.coerceAtMost(PRECISION_MAX)
        if (d - margen < DISTANCIA) return nada
        if (e.lejosDesde == 0L) return Salida(false, e.ahora, e.avisadoPara, d.toInt())
        if (e.ahora - e.lejosDesde < CONFIRMAR) return Salida(false, e.lejosDesde, e.avisadoPara, d.toInt())
        return Salida(true, 0, c.t, d.toInt())
    }

    /** Distancia en metros (haversine). */
    fun metros(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1); val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * asin(sqrt(a))
    }

    fun texto(m: Int) = "Está a ${if (m >= 1000) "%.1f km".format(m / 1000.0).replace('.', ',') else "$m m"}, donde la viste por última vez. ¿La llevas encima?"
}

/**
 * v1.2: qué decir cuando suena una llamada. Nombre si está en la agenda; si no, «número no agregado» y el número en cifras,
 * de tres en tres (los números de España sin el +34). Sin número (oculto o sin permiso): lo dice así. Puro, sin Android.
 */
object QuienLlama {
    fun texto(nombre: String?, numero: String?): String {
        if (!nombre.isNullOrBlank()) return "Te llama ${nombre.trim()}"
        val n = numero?.trim().orEmpty()
        val cifras = n.filter { it.isDigit() }
        if (cifras.isEmpty()) return "Te llama un número oculto"
        return "Número no agregado: " + cifrasDichas(n)
    }

    /** «6 0 0, 0 0 0, 0 0 1»: cada cifra suelta (el sintetizador las lee una a una) y una pausa cada tres. */
    fun cifrasDichas(numero: String): String {
        var d = numero.filter { it.isDigit() || it == '+' }
        var mas = false
        when {
            d.startsWith("+34") && d.length > 3 -> d = d.substring(3)
            d.startsWith("0034") && d.length > 4 -> d = d.substring(4)
            d.startsWith("+") -> { mas = true; d = d.substring(1) }
        }
        d = d.filter { it.isDigit() }
        val grupos = d.chunked(3).joinToString(", ") { g -> g.toList().joinToString(" ") }
        return (if (mas) "más " else "") + grupos
    }
}
