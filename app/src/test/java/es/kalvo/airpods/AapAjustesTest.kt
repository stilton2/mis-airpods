package es.kalvo.airpods

import org.junit.Assert.*
import org.junit.Test

/**
 * v1.2: paquetes AAP de doble toque, nombre, información y pulsaciones. Formatos de CAPod (`DefaultAapDeviceProfile`,
 * sus pruebas `DefaultAapDeviceProfileNewSettingsTest` y `DefaultAapDeviceProfileDeviceInfoTest`) y del disector de Wireshark.
 * El doble toque de AirPods 1/2 (ajuste 0x0C) no tiene captura pública: se prueba la ida y vuelta con nuestro orden supuesto.
 */
class AapAjustesTest {
    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    @Test fun ajusteComoCapod() {
        assertEquals("04 00 04 00 09 00 0C 03 02 00 00", Aap.hex(Aap.ajuste(0x0C, 0x03, 0x02)))
        // CAPod SetStemConfig(0x02) = buildSettingsMessage(0x39, 0x02)
        assertEquals("04 00 04 00 09 00 39 02 00 00 00", Aap.hex(Aap.reclamarPulsaciones(0x02)))
        assertEquals("04 00 04 00 09 00 39 00 00 00 00", Aap.hex(Aap.reclamarPulsaciones(0)))
    }

    @Test fun dobleToqueCodificar() {
        // Orden supuesto (como 0x16 en LibrePods): primer byte derecho, segundo izquierdo.
        assertEquals("04 00 04 00 09 00 0C 02 03 00 00", Aap.hex(Aap.dobleToque(Aap.Toque.SIGUIENTE, Aap.Toque.PAUSA)))
        assertEquals("04 00 04 00 09 00 0C 03 02 00 00", Aap.hex(Aap.dobleToque(Aap.Toque.SIGUIENTE, Aap.Toque.PAUSA, alReves = true)))
        assertEquals("04 00 04 00 09 00 0C 7F 01 00 00", Aap.hex(Aap.dobleToque(Aap.Toque.ASISTENTE, Aap.Toque.NADA)))
    }

    @Test fun dobleToqueLeerIdaYVuelta() {
        for (alReves in listOf(false, true)) for (i in Aap.Toque.entries) for (d in Aap.Toque.entries) {
            val dato = Aap.leer(Aap.dobleToque(i, d, alReves))!!
            assertEquals(Aap.MSG_CONTROL, dato.mensaje)
            val c = dato.control!!
            assertEquals(Aap.CTRL_DOBLE_TOQUE, c.id)
            assertEquals(i to d, Aap.leerDobleToque(c, alReves))
            assertEquals(i.valor to d.valor, Ajustes.crudoDobleToque(c, alReves))
        }
    }

    @Test fun dobleToqueBasicoValeParaLosDos() {
        val c = Aap.leer(hex("04 00 04 00 09 00 04 01 00 00 00"))!!.control!!
        assertEquals(Aap.Toque.ASISTENTE to Aap.Toque.ASISTENTE, Aap.leerDobleToque(c))
        assertNull(Aap.leerDobleToque(Aap.leer(hex("04 00 04 00 09 00 0D 02 00 00 00"))!!.control!!))
    }

    @Test fun valoresDeToque() {
        assertEquals(Aap.Toque.ASISTENTE, Aap.Toque.de(1)); assertEquals(Aap.Toque.PAUSA, Aap.Toque.de(2))
        assertEquals(Aap.Toque.SIGUIENTE, Aap.Toque.de(3)); assertEquals(Aap.Toque.ANTERIOR, Aap.Toque.de(4))
        assertEquals(Aap.Toque.NADA, Aap.Toque.de(0x7F)); assertNull(Aap.Toque.de(0x09)); assertNull(Aap.Toque.de(-1))
    }

    @Test fun ajusteNoCambiaLaBateria() {
        val prev = Pods(0, 0x0F20, -50, 80, 80, 70, false, false, false, true, true, false, false, true, false, "")
        assertNull(Aap.aplicar(prev, Aap.leer(hex("04 00 04 00 09 00 0C 02 03 00 00"))!!, 0, 1000))
        assertNotNull(Aap.leer(hex("04 00 04 00 09 00 0D 02 00 00 00"))!!.control)
    }

    @Test fun renombrarComoCapod() {
        // CAPod `encode simple ASCII name full frame`.
        assertEquals("04 00 04 00 1A 00 01 06 00 4D 79 50 6F 64 73", Aap.hex(Aap.renombrar("MyPods")))
        val n = "Cascos de prueba ñ"
        val b = Aap.renombrar(n)
        assertEquals(n.toByteArray(Charsets.UTF_8).size, b[7].toInt() and 0xFF)
        assertEquals(n, String(b, 9, b.size - 9, Charsets.UTF_8))
        assertEquals("ABC", String(Aap.renombrar("  ABC  "), 9, 3, Charsets.UTF_8))
    }

    @Test fun renombrarRechazaVacioYLargo() {
        assertThrows(IllegalArgumentException::class.java) { Aap.renombrar("   ") }
        assertThrows(IllegalArgumentException::class.java) { Aap.renombrar("A".repeat(128)) }
        assertEquals(9 + 127, Aap.renombrar("A".repeat(127)).size)
    }

    @Test fun nombreDeInfoComoCapod() {
        // CAPod `truncated payload with only required system fields`: cabecera 02 ED 00 04 00 y luego «AirPods\0A2084\0…».
        val d = Aap.leer(hex("04 00 04 00 1D 00 02 ED 00 04 00 41 69 72 50 6F 64 73 00 41 32 30 38 34 00 41 70 70 6C 65 00"))!!
        assertEquals(Aap.MSG_INFO, d.mensaje)
        assertEquals("AirPods", d.nombre)
        assertNull(Aap.leer(hex("04 00 04 00 1D 00 02"))!!.nombre)
    }

    @Test fun pulsaciones() {
        val d = Aap.leer(hex("04 00 04 00 19 00 06 01"))!!.pulsacion!!
        assertTrue(d.doble); assertEquals(1, d.auricular)
        val s = Aap.leer(hex("04 00 04 00 19 00 05 02"))!!.pulsacion!!
        assertFalse(s.doble); assertEquals(2, s.auricular)
        assertNull(Aap.leer(hex("04 00 04 00 19 00 06"))!!.pulsacion)
    }

    @Test fun queAuricularPorTecla() {
        val P = Aap.Toque.PAUSA; val S = Aap.Toque.SIGUIENTE
        assertEquals(1, QueAuricular.porTecla(P, P, S))
        assertEquals(2, QueAuricular.porTecla(S, P, S))
        assertEquals(0, QueAuricular.porTecla(P, P, P)) // los dos iguales: no se sabe
        assertEquals(0, QueAuricular.porTecla(Aap.Toque.ANTERIOR, P, S))
        assertEquals(0, QueAuricular.porTecla(P, null, null))
    }

    @Test fun queAccion() {
        assertEquals("a", QueAuricular.accion(2, false, "a", "b"))
        assertEquals("b", QueAuricular.accion(2, true, "a", "b"))
        assertEquals("a", QueAuricular.accion(1, true, "a", "b"))
        assertEquals("a", QueAuricular.accion(0, true, "a", "b"))
    }
}
