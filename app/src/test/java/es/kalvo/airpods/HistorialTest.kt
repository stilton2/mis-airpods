package es.kalvo.airpods

import org.junit.Assert.*
import org.junit.Test

/** v1.2: gráfica de batería: qué se guarda, cuánto dura cada carga y la tendencia. Lecturas inventadas. */
class HistorialTest {
    private val M = 60_000L
    private val H = 60 * M

    /** Izquierdo fuera de la caja gastando de [desde] a [hasta] en [horas], lecturas cada 10 min. */
    private fun uso(t0: Long, desde: Int, hasta: Int, horas: Double): List<Lectura> {
        val pasos = (horas * 6).toInt()
        return (0..pasos).map { i -> Lectura(t0 + i * 10 * M, desde - (desde - hasta) * i / pasos, 90, 70, derEnCaja = true, izqEnOreja = true) }
    }

    @Test fun banderasIdaYVuelta() {
        val l = Lectura(5, 50, 60, 70, izqCarga = true, cajaCarga = true, derEnCaja = true, izqEnOreja = true)
        assertEquals(l, Lectura.de(5, 50, 60, 70, l.banderas()))
    }

    @Test fun queSeGuarda() {
        val a = Lectura(0, 50, 60, 70)
        assertTrue(Historial.guardar(null, a))
        assertFalse(Historial.guardar(a, a.copy(t = 5 * M)))
        assertTrue(Historial.guardar(a, a.copy(t = 15 * M)))
        assertTrue(Historial.guardar(a, a.copy(t = M, izq = 49)))
        assertFalse(Historial.guardar(null, Lectura(0, -1, -1, -1)))
    }

    @Test fun unaDescargaDeCincoHoras() {
        val d = Historial.descargas(uso(0, 100, 50, 2.5), Lado.IZQ)
        assertEquals(1, d.size)
        assertEquals(50, d[0].caida)
        assertEquals(5.0, d[0].porCarga, 0.01)
        assertTrue(Historial.descargas(uso(0, 100, 50, 2.5), Lado.DER).isEmpty()) // el derecho estaba en la caja
    }

    @Test fun huecoLargoCortaYTramosCortosNoCuentan() {
        val l = uso(0, 100, 80, 1.0) + uso(3 * H, 80, 60, 1.0)
        val d = Historial.descargas(l, Lado.IZQ)
        assertEquals(2, d.size)
        // Menos de 10 puntos o de 15 minutos: no cuenta.
        assertTrue(Historial.descargas(uso(0, 100, 95, 1.0), Lado.IZQ).isEmpty())
        assertTrue(Historial.descargas(uso(0, 100, 50, 0.2), Lado.IZQ).isEmpty()) // 12 min
    }

    @Test fun cargarCortaElTramo() {
        val l = uso(0, 100, 70, 1.0) + Lectura(70 * M, 70, 90, 70, izqCarga = true, izqEnCaja = true) + uso(80 * M, 100, 80, 1.0)
        assertEquals(2, Historial.descargas(l, Lado.IZQ).size)
    }

    @Test fun cajaDuraDias() {
        val D = Db.DIA
        val l = listOf(
            Lectura(0, 100, 100, 100, cajaCarga = true),
            Lectura(1 * H, 100, 100, 100),
            Lectura(1 * D, 100, 100, 75),
            Lectura(2 * D, 100, 100, 50),
            Lectura(2 * D + H, 100, 100, 50, cajaCarga = true),
        )
        val d = Historial.descargas(l, Lado.CAJA)
        assertEquals(1, d.size); assertEquals(50, d[0].caida)
        assertEquals(4.0, d[0].porCarga / 24, 0.1) // ~4 días por carga entera
    }

    @Test fun tendencia() {
        val D = Db.DIA
        val ahora = 40 * D
        fun d(fin: Long, horas: Double) = Descarga(Lado.IZQ, fin - (horas * H / 2).toLong(), fin, 100, 50)
        val l = listOf(d(10 * D, 5.0), d(12 * D, 5.0), d(35 * D, 4.0), d(38 * D, 4.0))
        val c = Historial.tendencia(l, ahora)!!
        assertEquals(-0.2, c, 0.01)
        assertEquals("Un 20 % menos que hace dos semanas", Historial.textoTendencia(c))
        assertEquals("Rinden igual que hace dos semanas", Historial.textoTendencia(0.01))
        assertNull(Historial.tendencia(l.take(3), ahora))
        assertEquals("4 h 30 min", Historial.horasTexto(4.5)); assertEquals("45 min", Historial.horasTexto(0.75))
    }
}
