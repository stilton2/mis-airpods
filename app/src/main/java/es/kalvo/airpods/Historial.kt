package es.kalvo.airpods

import kotlin.math.roundToInt

/**
 * v1.2: historial de batería. Cada lectura guardada (tabla `pilas`) y las cuentas que salen de ellas: cuánto dura
 * cada carga de cada auricular y de la caja, y si van a menos (desgaste). Todo puro, sin Android, para probarlo.
 */
data class Lectura(
    val t: Long, val izq: Int, val der: Int, val caja: Int,
    val izqCarga: Boolean = false, val derCarga: Boolean = false, val cajaCarga: Boolean = false,
    val izqEnCaja: Boolean = false, val derEnCaja: Boolean = false,
    val izqEnOreja: Boolean = false, val derEnOreja: Boolean = false,
) {
    fun banderas(): Int {
        var b = 0
        listOf(izqCarga, derCarga, cajaCarga, izqEnCaja, derEnCaja, izqEnOreja, derEnOreja).forEachIndexed { i, v -> if (v) b = b or (1 shl i) }
        return b
    }

    /** Mismos datos (para no guardar dos veces lo mismo). */
    fun igual(o: Lectura) = copy(t = 0) == o.copy(t = 0)

    companion object {
        fun de(t: Long, izq: Int, der: Int, caja: Int, b: Int): Lectura {
            fun x(i: Int) = (b shr i) and 1 == 1
            return Lectura(t, izq, der, caja, x(0), x(1), x(2), x(3), x(4), x(5), x(6))
        }

        fun de(p: Pods) = Lectura(p.t, p.izq, p.der, p.caja, p.izqCarga, p.derCarga, p.cajaCarga,
            p.izqEnCaja, p.derEnCaja, p.izqEnOreja, p.derEnOreja)
    }
}

enum class Lado(val texto: String) { IZQ("Izquierdo"), DER("Derecho"), CAJA("Caja") }

/** Un tramo gastando batería: de [desde] % a [hasta] % entre [ini] y [fin]. */
data class Descarga(val lado: Lado, val ini: Long, val fin: Long, val desde: Int, val hasta: Int) {
    val caida get() = desde - hasta
    val horas get() = (fin - ini) / 3_600_000.0
    /** Horas que daría una carga entera (100 %) a ese ritmo. En la caja, días. */
    val porCarga get() = if (caida <= 0) 0.0 else horas * 100.0 / caida
}

object Historial {
    /** Más de esto sin lecturas corta un tramo de un auricular (fuera de la caja y sin conectar no gasta casi). */
    const val HUECO_AURICULAR = 30 * 60_000L
    const val CAIDA_MIN_AURICULAR = 10
    const val DURACION_MIN_AURICULAR = 15 * 60_000L
    const val CAIDA_MIN_CAJA = 5
    /** Datos de Apple para AirPods 2 (como en [Estimacion]): 5 h de música por carga. */
    const val HORAS_FABRICA = 5.0
    /** Guardar como mucho una lectura igual cada tanto (las distintas, siempre). */
    const val CADA = 15 * 60_000L

    /** Si hay que guardar [nueva] sabiendo la [anterior] guardada. */
    fun guardar(anterior: Lectura?, nueva: Lectura): Boolean {
        if (nueva.izq < 0 && nueva.der < 0 && nueva.caja < 0) return false
        if (anterior == null) return true
        return !anterior.igual(nueva) || nueva.t - anterior.t >= CADA
    }

    /** Tramos de descarga de un auricular: fuera de la caja y sin cargar, sin huecos largos. */
    fun descargas(l: List<Lectura>, lado: Lado): List<Descarga> {
        if (lado == Lado.CAJA) return descargasCaja(l)
        val r = mutableListOf<Descarga>()
        var ini: Lectura? = null; var ult: Lectura? = null; var maxPc = -1
        fun pc(x: Lectura) = if (lado == Lado.IZQ) x.izq else x.der
        fun gastando(x: Lectura) = pc(x) >= 0 && !(if (lado == Lado.IZQ) x.izqCarga || x.izqEnCaja else x.derCarga || x.derEnCaja)
        fun cerrar() {
            val a = ini; val b = ult
            if (a != null && b != null) {
                val d = Descarga(lado, a.t, b.t, maxPc, pc(b))
                if (d.caida >= CAIDA_MIN_AURICULAR && b.t - a.t >= DURACION_MIN_AURICULAR) r += d
            }
            ini = null; ult = null; maxPc = -1
        }
        for (x in l.sortedBy { it.t }) {
            val u = ult
            if (!gastando(x)) { cerrar(); continue }
            if (u != null && x.t - u.t > HUECO_AURICULAR) cerrar()
            if (ini == null) { ini = x; maxPc = pc(x) }
            // Un salto hacia arriba sin pasar por la caja = otra lectura más fiable (BLE en decenas → AAP al 1 %): se empieza de nuevo.
            if (pc(x) > maxPc + 5) { cerrar(); ini = x; maxPc = pc(x) }
            ult = x
        }
        cerrar()
        return r
    }

    /** La caja: de que deja de cargar a que vuelve a cargar (pueden ser días; sin límite de hueco). */
    private fun descargasCaja(l: List<Lectura>): List<Descarga> {
        val r = mutableListOf<Descarga>()
        var ini: Lectura? = null; var ult: Lectura? = null
        fun cerrar() {
            val a = ini; val b = ult
            if (a != null && b != null && a.caja - b.caja >= CAIDA_MIN_CAJA) r += Descarga(Lado.CAJA, a.t, b.t, a.caja, b.caja)
            ini = null; ult = null
        }
        for (x in l.sortedBy { it.t }) {
            if (x.caja < 0) continue
            if (x.cajaCarga) { cerrar(); continue }
            val a = ini
            if (a == null || x.caja > (ult?.caja ?: x.caja) + 5) { cerrar(); ini = x }
            ult = x
        }
        cerrar()
        return r
    }

    /** Media de horas por carga (auriculares) de las descargas dadas; null si no hay. */
    fun media(d: List<Descarga>): Double? = if (d.isEmpty()) null else d.sumOf { it.porCarga * it.caida } / d.sumOf { it.caida }

    /**
     * Tendencia: compara las cargas de las últimas 2 semanas con las de antes (hasta 60 días). Necesita al menos 2 de cada.
     * Devuelve el cambio en tanto por uno (-0.12 = rinden un 12 % menos) o null si aún no hay datos.
     */
    fun tendencia(d: List<Descarga>, ahora: Long): Double? {
        val corte = ahora - 14 * Db.DIA
        val recientes = d.filter { it.fin >= corte }
        val antes = d.filter { it.fin < corte }
        if (recientes.size < 2 || antes.size < 2) return null
        val a = media(antes) ?: return null
        val b = media(recientes) ?: return null
        return if (a <= 0) null else b / a - 1
    }

    /** «Rinden igual que antes», «Un 12 % menos que hace dos semanas»… */
    fun textoTendencia(cambio: Double?): String = when {
        cambio == null -> "Aún no hay datos para ver si van a menos"
        cambio <= -0.05 -> "Un ${(-cambio * 100).roundToInt()} % menos que hace dos semanas"
        cambio >= 0.05 -> "Un ${(cambio * 100).roundToInt()} % más que hace dos semanas"
        else -> "Rinden igual que hace dos semanas"
    }

    /** «4 h 30 min» para horas con decimales. */
    fun horasTexto(h: Double): String {
        val m = (h * 60).roundToInt()
        return if (m >= 60) "${m / 60} h" + (if (m % 60 > 0) " ${m % 60} min" else "") else "$m min"
    }
}
