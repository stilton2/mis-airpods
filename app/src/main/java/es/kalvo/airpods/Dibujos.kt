package es.kalvo.airpods

/**
 * v1.4: dibujos propios de cada familia de modelos (res/drawable/dib_*.xml, vectores hechos para esta app).
 * [izq]/[der]: cada auricular (en cascos, los cascos); [caja]: null si el modelo no tiene caja.
 */
object Dibujos {
    data class Juego(val izq: Int, val der: Int, val caja: Int?)

    fun de(familia: Familia?): Juego = when (familia) {
        Familia.AIRPODS_3 -> Juego(R.drawable.dib_airpods3_izq, R.drawable.dib_airpods3_der, R.drawable.dib_airpods3_caja)
        Familia.AIRPODS_4 -> Juego(R.drawable.dib_airpods4_izq, R.drawable.dib_airpods4_der, R.drawable.dib_airpods4_caja)
        Familia.PRO -> Juego(R.drawable.dib_pro_izq, R.drawable.dib_pro_der, R.drawable.dib_pro_caja)
        Familia.BEATS -> Juego(R.drawable.dib_beats_izq, R.drawable.dib_beats_der, R.drawable.dib_beats_caja)
        Familia.CASCOS -> Juego(R.drawable.dib_cascos, R.drawable.dib_cascos, null)
        Familia.AIRPODS_1_2, null -> Juego(R.drawable.dib_airpods12_izq, R.drawable.dib_airpods12_der, R.drawable.dib_airpods12_caja)
    }

    /** Por código de modelo. Los Beats de cuello (una batería, sin caja) usan el auricular de Beats. */
    fun de(codigo: Int): Juego {
        val m = Apple.modelo(codigo)
        val j = de(m?.familia)
        return if (m != null && !m.doble && m.familia == Familia.BEATS) j.copy(caja = null) else j
    }

    /** El modelo que se enseña: el elegido/aprendido; si aún no se sabe, el del último dato. */
    fun modeloQueSeVe(e: Estado, ultimo: Pods?): Int = e.modeloBle.takeIf { it != 0 } ?: ultimo?.modelo ?: 0
}
