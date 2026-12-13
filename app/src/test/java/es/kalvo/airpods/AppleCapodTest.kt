package es.kalvo.airpods

import org.junit.Assert.*
import org.junit.Test

/**
 * Anuncios reales sacados de las pruebas de CAPod (d4rken-org/capod, GPL-3.0): `AirPodsGen2Test.kt`, `AirPodsGen1Test.kt`,
 * `AirPodsProTest.kt`. Los valores esperados son los de CAPod.
 */
class AppleCapodTest {
    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    @Test fun airPodsGen2DelVecino() {
        val p = Apple.decodificar(hex("07 19 01 0F 20 02 F9 8F 01 00 05 F2 7E 14 E0 54 0A 53 69 5B 7D F2 15 1F D7 B1 12"), -60, 0)!!
        assertEquals(0x0F20, p.modelo)
        assertEquals(-1, p.izq); assertEquals(90, p.der); assertEquals(-1, p.caja)
        assertFalse(p.izqCarga); assertFalse(p.derCarga); assertFalse(p.cajaCarga)
        assertFalse(p.izqEnOreja); assertTrue(p.derEnOreja)
        assertFalse(p.tapaSabida) // CAPod: NOT_IN_CASE
        assertFalse(p.izqEnCaja); assertFalse(p.derEnCaja)
    }

    @Test fun airPodsGen1EnCajaAbierta() {
        val p = Apple.decodificar(hex("07 19 01 02 20 55 AF 56 31 00 00 6F E4 DF 10 AF 10 60 81 03 3B 76 D9 C7 11 22 88"), -60, 0)!!
        assertEquals(100, p.izq); assertEquals(-1, p.der); assertEquals(60, p.caja)
        assertTrue(p.cajaCarga); assertFalse(p.izqCarga); assertTrue(p.derCarga)
        assertFalse(p.izqEnOreja); assertFalse(p.derEnOreja)
        assertTrue(p.tapaSabida); assertTrue(p.tapaAbierta) // CAPod: OPEN
        assertTrue(p.todoEnCaja)
    }

    @Test fun airPodsProEnCaja() {
        val p = Apple.decodificar(hex("07 19 01 0E 20 54 AA B5 31 00 00 E0 0C A7 8A 60 4B D3 7D F4 60 4F 2C 73 E9 A7 F4"), -60, 0)!!
        assertEquals(1, p.mic) // CAPod: isLeftPodMicrophone
        assertEquals(100, p.izq); assertEquals(100, p.der); assertEquals(50, p.caja)
        assertFalse(p.cajaCarga); assertTrue(p.izqCarga); assertTrue(p.derCarga)
    }

    @Test fun airPodsProFuera() {
        val p = Apple.decodificar(hex("07 19 01 0E 20 00 F3 8F 02 00 04 79 C6 3F F9 C3 15 D9 11 A1 3C B1 58 66 B9 8B 67"), -60, 0)!!
        assertEquals(2, p.mic)
        assertEquals(-1, p.izq); assertEquals(30, p.der); assertEquals(-1, p.caja)
        assertFalse(p.izqCarga); assertFalse(p.derCarga); assertFalse(p.cajaCarga)
    }
}
