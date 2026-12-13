package es.kalvo.airpods

import org.junit.Assert.*
import org.junit.Test

/** v1.3: solo el derecho puesto, no mezclar AirPods ajenos, actividad solo conectados y devolver el tono de llamada. */
class V13Test {
    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    /** Anuncio tipo 07 de AirPods 2 (0x0F20) con [estado] y [pilas]. */
    private fun anuncio(estado: Int, pilas: Int, modelo: Int = 0x0F20, caja: Int = 0x8): ByteArray {
        val d = ByteArray(27)
        d[0] = 0x07; d[1] = 0x19; d[2] = 0x01
        d[3] = (modelo shr 8).toByte(); d[4] = (modelo and 0xFF).toByte()
        d[5] = estado.toByte(); d[6] = pilas.toByte(); d[7] = caja.toByte(); d[8] = 0x01
        return d
    }

    // ---------- 2. Solo el derecho puesto ----------

    @Test fun soloElDerechoPuestoAnuncioRealDeCapod() {
        // AirPods 2 reales de la prueba de CAPod (AirPodsGen2Test): solo el derecho, en la oreja, 90 %.
        val p = Apple.decodificar(hex("07 19 01 0F 20 02 F9 8F 01 00 05 F2 7E 14 E0 54 0A 53 69 5B 7D F2 15 1F D7 B1 12"), -50, 0)!!
        assertEquals(90, p.der); assertEquals(-1, p.izq)
        assertTrue(p.derEnOreja); assertFalse(p.izqEnOreja)
        assertEquals(2, p.mic)
    }

    @Test fun soloElDerechoPuestoLoEmiteElDerecho() {
        // Emite el derecho (bit5 = 0), fuera de la caja, en la oreja (bit1); el otro en la caja (bit4).
        // Pilas: el que emite en el nibble bajo → der 90, izq 20.
        val p = Apple.decodificar(anuncio(estado = 0x12, pilas = 0x29), -45, 0)!!
        assertEquals(90, p.der); assertEquals(20, p.izq)
        assertTrue(p.derEnOreja); assertFalse(p.izqEnOreja)
        assertFalse(p.derEnCaja); assertTrue(p.izqEnCaja)
        assertEquals(2, p.mic)
    }

    @Test fun soloElDerechoPuestoLoEmiteElIzquierdoDesdeLaCaja() {
        // Emite el izquierdo (bit5) desde la caja (bit6); el derecho en la oreja (bit1 por la regla de CAPod).
        val p = Apple.decodificar(anuncio(estado = 0x62, pilas = 0x92), -45, 0)!!
        assertEquals(20, p.izq); assertEquals(90, p.der)
        assertTrue(p.derEnOreja); assertFalse(p.izqEnOreja)
        assertTrue(p.izqEnCaja); assertFalse(p.derEnCaja)
        assertEquals(2, p.mic)
    }

    @Test fun aapSinPrincipalUsaElMicrofonoDelUltimoDato() {
        // Antes: sin saber el principal se suponía el izquierdo → con solo el derecho puesto salía al revés.
        val prev = Apple.decodificar(anuncio(estado = 0x12, pilas = 0x29), -45, 0)!!
        val d = Aap.Dato(0x0004, Aap.MSG_OREJA, principal = Aap.Sitio.OREJA, secundario = Aap.Sitio.CAJA)
        val p = Aap.aplicar(prev, d, 0, 10)!!
        assertTrue(p.derEnOreja); assertFalse(p.izqEnOreja)
        assertTrue(p.izqEnCaja); assertFalse(p.derEnCaja)
    }

    @Test fun principalIzquierdoPorOrden() {
        assertFalse(Aap.principalIzquierdo(2, 1, 1))   // manda lo que dice la sesión
        assertTrue(Aap.principalIzquierdo(0, 1, 2))    // luego el mismo paquete
        assertFalse(Aap.principalIzquierdo(0, null, 2)) // luego el micrófono del último dato
        assertTrue(Aap.principalIzquierdo(0, null, 0))  // sin nada: el izquierdo
    }

    // ---------- 2b. No mezclar AirPods ajenos ----------

    private fun pods(rssi: Int, dir: String, modelo: Int = 0x0F20, izq: Int = 50) =
        Apple.decodificar(anuncio(estado = 0x12, pilas = (izq / 10 shl 4) or 9, modelo = modelo), rssi, 0, dir)!!

    @Test fun otrosModelosSeIgnoran() {
        val pro2usbc = pods(-40, "AA", modelo = 0x2420)
        val pro3 = pods(-42, "BB", modelo = 0x2720)
        val mios = pods(-55, "CC")
        val r = Logica.elegir(listOf(pro2usbc, pro3, mios), 0x0F20, "", null, 1_000)
        assertSame(mios, r.pods); assertEquals(2, r.ajenos); assertEquals("CC", r.pegado!!.dir)
        assertNull(Logica.elegir(listOf(pro2usbc), 0x0F20, "", null, 1_000).pods)
    }

    @Test fun seQuedaConLosMismosAunqueHayaOtrosIgualesCerca() {
        val pegado = Logica.Pegado("CC", 1_000, -55)
        val vecino = pods(-48, "DD", izq = 70)  // otros AirPods 2, algo más fuertes
        assertNull(Logica.elegir(listOf(vecino), 0x0F20, "", pegado, 5_000).pods)
        val mios = pods(-58, "CC")
        assertSame(mios, Logica.elegir(listOf(vecino, mios), 0x0F20, "", pegado, 5_000).pods)
    }

    @Test fun cambiaSiOtrosEstanMuchoMasCerca() {
        // Si al principio nos pegamos a unos de lejos, los de la oreja (15 dB más y fuertes) ganan.
        val pegado = Logica.Pegado("DD", 1_000, -75)
        val mios = pods(-45, "CC")
        val r = Logica.elegir(listOf(mios), 0x0F20, "", pegado, 5_000)
        assertSame(mios, r.pods); assertEquals("CC", r.pegado!!.dir)
    }

    @Test fun elPegadoCaducaYSeVuelveAElegir() {
        val pegado = Logica.Pegado("CC", 1_000, -55)
        val nuevaDir = pods(-50, "EE") // los AirPods cambian de dirección cada ~15 min
        assertNull(Logica.elegir(listOf(nuevaDir), 0x0F20, "", pegado, 1_000 + 60_000).pods)
        assertSame(nuevaDir, Logica.elegir(listOf(nuevaDir), 0x0F20, "", pegado, 1_000 + Logica.PEGADO_MAX + 1).pods)
        // Uno nuevo y flojo no se elige.
        assertNull(Logica.elegir(listOf(pods(-85, "FF")), 0x0F20, "", null, 0).pods)
    }

    @Test fun laDireccionDeLosEmparejadosGanaSiempre() {
        val pegado = Logica.Pegado("DD", 1_000, -40)
        val vecino = pods(-40, "DD")
        val mios = pods(-80, "44:F0:9E:00:00:01")
        val r = Logica.elegir(listOf(vecino, mios), 0x0F20, "44:f0:9e:00:00:01", pegado, 2_000)
        assertSame(mios, r.pods)
    }

    // ---------- 6. Actividad solo con los AirPods conectados ----------

    @Test fun actividadSoloConectadosOCajaEnElCoche() {
        assertTrue(Logica.seguirActividad(true, false, 0, 0))
        assertFalse(Logica.seguirActividad(false, false, 0, 0))
        assertTrue(Logica.seguirActividad(false, true, 0, 100, recienDesconectado = true))
        assertTrue(Logica.seguirActividad(false, true, 200, 100))
        assertFalse(Logica.seguirActividad(false, true, 200, 300))   // pasadas las 2 h
        assertFalse(Logica.seguirActividad(false, true, 0, 100))     // al arrancar sin hora: fuera
    }

    // ---------- 5. Tono de llamada ----------

    private class AudioFalso(var modo: Int = TonoLlamada.MODO_NORMAL, var vol: Int = 5, var falla: Boolean = false,
                             var unmuteDevuelveModo: Boolean = true) : TonoLlamada.Audio {
        var mute = false
        var volGuardado = vol
        val hechos = mutableListOf<String>()
        override fun modo() = modo
        override fun volumen() = if (mute) 0 else vol
        override fun silenciado() = mute
        override fun silenciar() {
            if (falla) throw SecurityException("no")
            hechos += "mute"; mute = true; modo = 1 // Samsung pasa a vibración
        }
        override fun quitarSilencio() { hechos += "unmute"; mute = false; if (unmuteDevuelveModo) modo = TonoLlamada.MODO_NORMAL }
        override fun ponerModo(m: Int) { hechos += "modo$m"; modo = m }
        override fun ponerVolumen(v: Int) { hechos += "vol$v"; vol = v }
    }

    private class MemoriaFalsa : TonoLlamada.Memoria {
        override var silenciado = false
        override var modoAntes = -1
        override var volAntes = -1
    }

    @Test fun silenciaYDevuelveComoEstaba() {
        val a = AudioFalso(); val m = MemoriaFalsa()
        assertTrue(TonoLlamada.silenciar(a, m))
        assertTrue(m.silenciado); assertEquals(TonoLlamada.MODO_NORMAL, m.modoAntes); assertEquals(5, m.volAntes)
        assertTrue(TonoLlamada.restaurar(a, m))
        assertEquals(TonoLlamada.MODO_NORMAL, a.modo); assertEquals(5, a.volumen()); assertFalse(a.mute)
        assertFalse(m.silenciado)
        // Al descolgar y al colgar se vuelve a llamar: la segunda vez no hace nada.
        assertFalse(TonoLlamada.restaurar(a, m))
        assertEquals(listOf("mute", "unmute"), a.hechos)
    }

    @Test fun siYaEstabaEnVibracionOSinVolumenNoToca() {
        val vib = AudioFalso(modo = 1); val m = MemoriaFalsa()
        assertFalse(TonoLlamada.silenciar(vib, m)); assertFalse(m.silenciado); assertTrue(vib.hechos.isEmpty())
        val cero = AudioFalso(vol = 0)
        assertFalse(TonoLlamada.silenciar(cero, m)); assertTrue(cero.hechos.isEmpty())
        assertFalse(TonoLlamada.restaurar(vib, m))
    }

    @Test fun siQuitarElSilencioNoDevuelveElModoSePone() {
        val a = AudioFalso(unmuteDevuelveModo = false); val m = MemoriaFalsa()
        TonoLlamada.silenciar(a, m)
        TonoLlamada.restaurar(a, m)
        assertEquals(TonoLlamada.MODO_NORMAL, a.modo)
        assertEquals(listOf("mute", "unmute", "modo2"), a.hechos)
    }

    @Test fun siFallaAlSilenciarQuedaComoEstaba() {
        val a = AudioFalso(falla = true); val m = MemoriaFalsa()
        assertFalse(TonoLlamada.silenciar(a, m))
        assertFalse(m.silenciado); assertEquals(TonoLlamada.MODO_NORMAL, a.modo)
    }

    @Test fun trasCerrarseLaAppSeDevuelveConLoGuardado() {
        // La memoria (en la app, en disco) sobrevive; el audio es otro objeto (otra vez arrancada).
        val m = MemoriaFalsa()
        TonoLlamada.silenciar(AudioFalso(), m)
        val tras = AudioFalso(modo = 1).apply { mute = true }
        assertTrue(TonoLlamada.restaurar(tras, m))
        assertEquals(TonoLlamada.MODO_NORMAL, tras.modo); assertFalse(tras.mute); assertEquals(5, tras.volumen())
    }
}
