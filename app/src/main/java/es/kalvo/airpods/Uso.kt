package es.kalvo.airpods

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Un rato con algún auricular puesto (detección de oreja de los AirPods). */
data class Rato(val ini: Long, val fin: Long)

/**
 * v1.2: tiempo de uso. Cuenta los ratos con algún auricular en la oreja, las horas por día y el aviso de muchas horas
 * seguidas. Quitarse los auriculares menos de [HUECO] no corta el «seguidas» (te lo quitas para hablar con alguien).
 * Puro, sin Android.
 */
object Uso {
    const val HUECO = 3 * 60_000L

    /** Estado del rato en marcha. [guardar]: rato que se acaba de cerrar (va a la base). */
    data class Paso(val usoDesde: Long, val seguidoDesde: Long, val ultimoFin: Long, val guardar: Rato? = null)

    /**
     * Cambia «puesto» (algún auricular en la oreja). [usoDesde] 0 = no estaba puesto.
     * Al ponérselos: empieza un rato; si hace menos de [HUECO] que se los quitó, sigue contando el «seguidas» de antes.
     * Al quitárselos: se cierra el rato y se guarda.
     */
    fun alCambiar(puesto: Boolean, t: Long, usoDesde: Long, seguidoDesde: Long, ultimoFin: Long): Paso {
        val estaba = usoDesde > 0
        return when {
            puesto && !estaba -> {
                val sigue = seguidoDesde > 0 && ultimoFin > 0 && t - ultimoFin <= HUECO
                Paso(t, if (sigue) seguidoDesde else t, ultimoFin)
            }
            !puesto && estaba -> Paso(0, seguidoDesde, t, Rato(usoDesde, t).takeIf { t > usoDesde })
            else -> Paso(usoDesde, seguidoDesde, ultimoFin)
        }
    }

    /** Si toca avisar de muchas horas seguidas (una vez por tirada). */
    fun debeAvisar(puesto: Boolean, seguidoDesde: Long, ahora: Long, umbralMin: Int, avisadoPara: Long): Boolean =
        puesto && seguidoDesde > 0 && avisadoPara != seguidoDesde && umbralMin > 0 && ahora - seguidoDesde >= umbralMin * 60_000L

    /**
     * Milisegundos puestos por día, de [hasta] hacia atrás [dias] días (el primero es el más antiguo).
     * Los ratos que cruzan la medianoche se reparten. [enMarcha]: el rato abierto ahora (ini, ahora), si lo hay.
     */
    fun porDia(ratos: List<Rato>, hasta: LocalDate, dias: Int, zona: ZoneId): List<Pair<LocalDate, Long>> {
        val r = mutableListOf<Pair<LocalDate, Long>>()
        for (k in dias - 1 downTo 0) {
            val dia = hasta.minusDays(k.toLong())
            val a = dia.atStartOfDay(zona).toInstant().toEpochMilli()
            val b = dia.plusDays(1).atStartOfDay(zona).toInstant().toEpochMilli()
            val ms = ratos.sumOf { x -> (minOf(x.fin, b) - maxOf(x.ini, a)).coerceAtLeast(0) }
            r += dia to ms
        }
        return r
    }

    fun hoy(ahora: Long, zona: ZoneId): LocalDate = Instant.ofEpochMilli(ahora).atZone(zona).toLocalDate()

    /** «2 h 15 min», «40 min», «0 min». */
    fun texto(ms: Long): String {
        val m = ms / 60_000
        return if (m >= 60) "${m / 60} h" + (if (m % 60 > 0) " ${m % 60} min" else "") else "$m min"
    }
}
