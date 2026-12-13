package es.kalvo.airpods

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** v1.2: «te dejas la caja», tiempo de uso y el texto de quién llama. Datos inventados (sin sitios ni números reales). */
class CajaUsoLlamadaTest {
    private val caja = CajaOlvidada.Caja(t = 1_000, lat = 40.0, lon = -3.0, precision = 10f)
    /** [m] metros al norte de la caja (0,001° de latitud ≈ 111 m). */
    private fun pos(m: Double, prec: Float = 10f) = Pos(40.0 + m / 111_195.0, -3.0, prec)
    private fun entrada(p: Pos?, ahora: Long, lejos: Long = 0, avisado: Long = 0, oreja: Boolean = true, todoEnCaja: Boolean = false,
                        vehiculo: Boolean = false, conectado: Boolean = true) =
        CajaOlvidada.Entrada(caja, p, ahora, conectado, oreja, todoEnCaja, vehiculo, false, avisado, lejos)

    @Test fun distancia() {
        assertEquals(111.2, CajaOlvidada.metros(40.0, -3.0, 40.001, -3.0), 0.5)
        assertEquals(0.0, CajaOlvidada.metros(40.0, -3.0, 40.0, -3.0), 0.001)
    }

    @Test fun avisaUnaVezAlAlejarse() {
        val a = CajaOlvidada.evaluar(entrada(pos(300.0), 10_000))
        assertFalse(a.aviso); assertEquals(10_000L, a.lejosDesde) // primera posición lejos: espera a confirmar
        val b = CajaOlvidada.evaluar(entrada(pos(350.0), 40_000, lejos = a.lejosDesde))
        assertFalse(b.aviso) // aún no ha pasado un minuto
        val c = CajaOlvidada.evaluar(entrada(pos(400.0), 80_000, lejos = a.lejosDesde))
        assertTrue(c.aviso); assertEquals(caja.t, c.avisadoPara); assertTrue(c.metros in 390..410)
        // Sin avisos repetidos para el mismo sitio de la caja.
        val d = CajaOlvidada.evaluar(entrada(pos(900.0), 200_000, lejos = 100_000, avisado = c.avisadoPara))
        assertFalse(d.aviso)
    }

    @Test fun enCasaNoAvisa() {
        // Andar por casa: a 60 m de la caja, aunque pase mucho tiempo.
        val a = CajaOlvidada.evaluar(entrada(pos(60.0), 10_000_000, lejos = 0))
        assertFalse(a.aviso); assertEquals(0L, a.lejosDesde)
        // El error del GPS se descuenta: 130 m con ±40 m no cuenta como lejos.
        assertEquals(0L, CajaOlvidada.evaluar(entrada(pos(130.0, 40f), 10_000)).lejosDesde)
    }

    @Test fun saltoDelGpsNoAvisa() {
        val a = CajaOlvidada.evaluar(entrada(pos(300.0), 10_000))
        val b = CajaOlvidada.evaluar(entrada(pos(20.0), 50_000, lejos = a.lejosDesde)) // vuelve: era un salto
        assertEquals(0L, b.lejosDesde)
        val c = CajaOlvidada.evaluar(entrada(pos(300.0), 120_000, lejos = b.lejosDesde))
        assertFalse(c.aviso)
    }

    @Test fun gpsMaloNoDecide() {
        val a = CajaOlvidada.evaluar(entrada(pos(500.0, 80f), 100_000, lejos = 10_000))
        assertFalse(a.aviso); assertEquals(10_000L, a.lejosDesde)
    }

    @Test fun casosQueNoAvisan() {
        val lejos = 10_000L; val ahora = 200_000L
        assertFalse(CajaOlvidada.evaluar(entrada(pos(500.0), ahora, lejos, oreja = false)).aviso)
        assertFalse(CajaOlvidada.evaluar(entrada(pos(500.0), ahora, lejos, todoEnCaja = true)).aviso)
        assertFalse(CajaOlvidada.evaluar(entrada(pos(500.0), ahora, lejos, vehiculo = true)).aviso)
        assertFalse(CajaOlvidada.evaluar(entrada(pos(500.0), ahora, lejos, conectado = false)).aviso)
        assertFalse(CajaOlvidada.evaluar(entrada(null, ahora, lejos)).aviso)
        assertFalse(CajaOlvidada.evaluar(entrada(pos(500.0), ahora, lejos).copy(caja = null)).aviso)
        assertTrue(CajaOlvidada.evaluar(entrada(pos(500.0), ahora, lejos)).aviso)
    }

    @Test fun usoAbreYCierra() {
        val a = Uso.alCambiar(true, 1_000, 0, 0, 0)
        assertEquals(1_000L, a.usoDesde); assertEquals(1_000L, a.seguidoDesde); assertNull(a.guardar)
        val b = Uso.alCambiar(false, 61_000, a.usoDesde, a.seguidoDesde, a.ultimoFin)
        assertEquals(0L, b.usoDesde); assertEquals(Rato(1_000, 61_000), b.guardar); assertEquals(61_000L, b.ultimoFin)
        // Igual que estaba: no cambia nada.
        val c = Uso.alCambiar(false, 70_000, b.usoDesde, b.seguidoDesde, b.ultimoFin)
        assertEquals(b.copy(guardar = null), c)
    }

    @Test fun usoSeguidasConHuecoCorto() {
        val fin = 3_600_000L
        val corto = Uso.alCambiar(true, fin + 2 * 60_000, 0, 1_000, fin)
        assertEquals(1_000L, corto.seguidoDesde) // menos de 3 min fuera: sigue la tirada
        val largo = Uso.alCambiar(true, fin + 10 * 60_000, 0, 1_000, fin)
        assertEquals(fin + 10 * 60_000, largo.seguidoDesde) // más: empieza otra
    }

    @Test fun usoAvisoUnaVez() {
        val desde = 1_000L
        assertFalse(Uso.debeAvisar(true, desde, desde + 119 * 60_000L, 120, 0))
        assertTrue(Uso.debeAvisar(true, desde, desde + 120 * 60_000L, 120, 0))
        assertFalse(Uso.debeAvisar(true, desde, desde + 300 * 60_000L, 120, desde)) // ya avisado esta tirada
        assertFalse(Uso.debeAvisar(false, desde, desde + 300 * 60_000L, 120, 0))   // no los lleva puestos
    }

    @Test fun usoPorDiaReparteLaMedianoche() {
        val z = ZoneId.of("UTC")
        val hoy = LocalDate.of(2026, 1, 10)
        val medianoche = hoy.atStartOfDay(z).toInstant().toEpochMilli()
        val r = listOf(Rato(medianoche - 30 * 60_000L, medianoche + 90 * 60_000L), Rato(medianoche + 5 * 3_600_000L, medianoche + 6 * 3_600_000L))
        val d = Uso.porDia(r, hoy, 3, z)
        assertEquals(3, d.size); assertEquals(hoy, d.last().first)
        assertEquals(0L, d[0].second)
        assertEquals(30 * 60_000L, d[1].second)
        assertEquals(150 * 60_000L, d[2].second)
        assertEquals("2 h 30 min", Uso.texto(d[2].second)); assertEquals("45 min", Uso.texto(45 * 60_000L)); assertEquals("3 h", Uso.texto(3 * 3_600_000L))
    }

    @Test fun quienLlama() {
        assertEquals("Te llama Contacto de prueba", QuienLlama.texto("Contacto de prueba", "+34 600 000 001"))
        assertEquals("Número no agregado: 6 0 0, 0 0 0, 0 0 1", QuienLlama.texto(null, "+34 600 000 001"))
        assertEquals("Número no agregado: 6 0 0, 0 0 0, 0 0 1", QuienLlama.texto("", "0034600000001"))
        assertEquals("Número no agregado: 9 0 0, 0 0 0, 0 0 0", QuienLlama.texto(null, "900000000"))
        assertEquals("Número no agregado: más 4 4 0, 0 0", QuienLlama.texto(null, "+44000"))
        assertEquals("Te llama un número oculto", QuienLlama.texto(null, null))
        assertEquals("Te llama un número oculto", QuienLlama.texto(null, ""))
        assertEquals("Te llama un número oculto", QuienLlama.texto(null, "Desconocido"))
    }
}
