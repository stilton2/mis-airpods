package es.kalvo.airpods

import org.junit.Assert.*
import org.junit.Test

/**
 * Paquetes AAP reales de las pruebas de CAPod (d4rken-org/capod, GPL-3.0): `AirPodsProAapSessionTest.kt`,
 * `AirPodsPro3AapSessionTest.kt`, `AapPacketTest.kt`, `DefaultAapDeviceProfileTest.kt`. Valores esperados los de CAPod.
 */
class AapTest {
    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    @Test fun saludoYNotificacionesComoCapod() {
        assertEquals("00 00 04 00 01 00 02 00 00 00 00 00 00 00 00 00", Aap.hex(Aap.SALUDO))
        assertEquals("04 00 04 00 0F 00 FF FF EF FF", Aap.hex(Aap.NOTIFICACIONES[0]))
        assertEquals("04 00 04 00 0F 00 FF FF FF FF", Aap.hex(Aap.NOTIFICACIONES[1]))
        assertEquals("04 00 04 00 4D 00 D7 00 00 00 00 00 00 00", Aap.hex(Aap.INIT_EXT))
        assertEquals(0x1001, Aap.PSM)
    }

    @Test fun bateriaEnCaja() {
        val d = Aap.leer(hex("04 00 04 00 04 00 03 02 01 64 01 01 04 01 64 01 01 08 01 56 02 01"))!!
        assertEquals(Aap.MSG_BATERIA, d.mensaje)
        assertEquals(100, d.der!!.porcentaje); assertTrue(d.der!!.cargando)
        assertEquals(100, d.izq!!.porcentaje); assertTrue(d.izq!!.cargando)
        assertEquals(86, d.caja!!.porcentaje); assertFalse(d.caja!!.cargando)
    }

    @Test fun bateriaFueraCajaSinDato() {
        val d = Aap.leer(hex("04 00 04 00 04 00 03 02 01 63 02 01 04 01 64 02 01 08 01 00 04 01"))!!
        assertEquals(99, d.der!!.porcentaje); assertFalse(d.der!!.cargando)
        assertTrue(d.caja!!.desconectado)
        // Mezclado con un estado anterior: la caja conserva su último % (no pasa a 0).
        val prev = Pods(0, 0x0F20, -50, 80, 80, 70, false, false, false, true, true, false, false, true, false, "")
        val p = Aap.aplicar(prev, d, 0, 1000)!!
        assertEquals(70, p.caja); assertEquals(100, p.izq); assertEquals(99, p.der); assertEquals("AAP", p.fuente)
    }

    @Test fun bateriaCargaOptimizada() {
        // Pro 3: 0x05 = cargando con carga optimizada; el orden de las entradas puede variar.
        val d = Aap.leer(hex("04 00 04 00 04 00 03 04 01 50 05 01 02 01 4F 05 01 08 01 30 01 01"))!!
        assertEquals(80, d.izq!!.porcentaje); assertTrue(d.izq!!.cargando)
        assertEquals(79, d.der!!.porcentaje); assertEquals(48, d.caja!!.porcentaje); assertTrue(d.caja!!.cargando)
    }

    @Test fun orejaYPrincipal() {
        val dos = Aap.leer(hex("04 00 04 00 06 00 02 02"))!!
        assertEquals(Aap.Sitio.CAJA, dos.principal); assertEquals(Aap.Sitio.CAJA, dos.secundario)
        val r = Aap.leer(hex("04 00 04 00 08 00 02 00 00 00"))!!
        assertEquals(2, r.principalEs)
        assertEquals(1, Aap.leer(hex("04 00 04 00 08 00 01 00 01 01"))!!.principalEs)
        // Principal (derecho) en la oreja, secundario (izquierdo) en la caja.
        val o = Aap.leer(hex("04 00 04 00 06 00 00 02"))!!
        val prev = Pods(0, 0x0F20, -50, 80, 80, 70, false, false, false, true, true, false, false, true, false, "")
        val p = Aap.aplicar(prev, o, 2, 1000)!!
        assertTrue(p.izqEnCaja); assertFalse(p.derEnCaja); assertTrue(p.derEnOreja); assertFalse(p.izqEnOreja)
        // Sacar el derecho es «sacar un auricular»: se guarda el sitio de la caja.
        assertEquals(listOf(Tipo.CAJA_SACADA), Logica.alCambiar(prev, p, enVehiculo = false, cajaEnVehiculo = false).sitios)
    }

    @Test fun respuestaAlSaludo() {
        val d = Aap.leer(hex("01 00 04 00 00 00 01 00 03 00 00 00 00 00 00 00 00 00"))!!
        assertEquals(0x0001, d.tipoPaquete); assertEquals(0, d.estadoSaludo)
    }

    @Test fun ajustesYCortosNoCambianNada() {
        val anc = Aap.leer(hex("04 00 04 00 09 00 0D 01 00 00 00"))!!
        assertNull(Aap.aplicar(null, anc, 0, 0))
        assertNull(Aap.leer(hex("04 00")))
        // Porcentaje imposible (127 tras cerrar la caja): se ignora.
        assertNull(Aap.leer(hex("04 00 04 00 04 00 01 08 01 7F 02 01"))!!.caja)
    }

    @Test fun estimacionesComoCapod() {
        assertEquals(8, Estimacion.minutosHastaLleno(90))          // «Cargando · 8m» con 90 % (captura real de CAPod)
        assertEquals("Al menos 3 cargas completas más para ambos auriculares", Estimacion.cargasCaja(90))
        assertEquals(270, Estimacion.minutosRestantes(90))
        assertEquals("4h 30m", Estimacion.duracion(270))
        assertNull(Estimacion.minutosHastaLleno(100))
        assertEquals("La caja está vacía, no quedan cargas para tus auriculares", Estimacion.cargasCaja(0))
        assertTrue(Estimacion.cargasCaja(20)!!.startsWith("No está claro"))
    }
}
