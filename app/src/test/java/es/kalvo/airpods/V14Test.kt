package es.kalvo.airpods

import org.junit.Assert.*
import org.junit.Test

/** v1.4: tabla de modelos, aprender el modelo solo, cascos (una batería), estimaciones por modelo y el widget. */
class V14Test {
    /** Anuncio tipo 07 con [modelo], [estado], [pilas] y la tapa abierta (byte 8 sin el bit 3). */
    private fun anuncio(modelo: Int, estado: Int, pilas: Int = 0x99, banderasCaja: Int = 0x08, tapa: Int = 0x01): ByteArray {
        val d = ByteArray(27)
        d[0] = 0x07; d[1] = 0x19; d[2] = 0x01
        d[3] = (modelo shr 8).toByte(); d[4] = (modelo and 0xFF).toByte()
        d[5] = estado.toByte(); d[6] = pilas.toByte(); d[7] = banderasCaja.toByte(); d[8] = tapa.toByte()
        return d
    }

    /** Los dos en la caja (bit 2) con la tapa abierta. */
    private fun cajaAbierta(modelo: Int, rssi: Int) = Apple.decodificar(anuncio(modelo, 0x24), rssi, 0)!!
    /** Fuera de la caja, el izquierdo puesto (bit 1), tapa sin saber. */
    private fun puesto(modelo: Int, rssi: Int) = Apple.decodificar(anuncio(modelo, 0x22), rssi, 0)!!
    /** Caja cerrada (no cuenta para aprender). */
    private fun cajaCerrada(modelo: Int, rssi: Int) = Apple.decodificar(anuncio(modelo, 0x24, tapa = 0x09), rssi, 0)!!

    private val A2 = 0x0F20
    private val PRO2 = 0x2420
    private val MAX = 0x0A20

    // ---------- tabla de modelos ----------

    @Test fun tablaSinCodigosRepetidosYConNombres() {
        val codigos = Apple.MODELOS.map { it.codigo }
        assertEquals(codigos.size, codigos.toSet().size)
        assertTrue(Apple.MODELOS.all { it.nombre.isNotBlank() && it.codigo and 0xFF == 0x20 })
        assertEquals("AirPods (2.ª gen.)", Apple.nombreModelo(A2))
        assertEquals("AirPods Pro (2.ª gen.) USB-C", Apple.nombreModelo(PRO2))
        assertEquals("AirPods Pro 3", Apple.nombreModelo(0x2720))
        assertEquals("Modelo 0x9920", Apple.nombreModelo(0x9920))
        assertEquals("AirPods", Apple.nombreModelo(0))
    }

    @Test fun familiasDeDibujo() {
        assertEquals(Familia.AIRPODS_1_2, Apple.modelo(0x0220)!!.familia)
        assertEquals(Familia.AIRPODS_3, Apple.modelo(0x1320)!!.familia)
        assertEquals(Familia.AIRPODS_4, Apple.modelo(0x1B20)!!.familia)
        assertEquals(Familia.PRO, Apple.modelo(0x1420)!!.familia)
        assertEquals(Familia.CASCOS, Apple.modelo(MAX)!!.familia)
        assertFalse(Apple.modelo(MAX)!!.doble)
        assertTrue(Apple.modelo(0x1220)!!.doble) // Beats Fit Pro: dos auriculares y caja
    }

    // ---------- cascos: una sola batería ----------

    @Test fun airPodsMaxUnaBateria() {
        // Nibble bajo de [6] = 7 → 70 %; banderas bit 0 = cargando; estado bit 5 = puestos.
        val p = Apple.decodificar(anuncio(MAX, 0x20, pilas = 0x07, banderasCaja = 0x1F), -50, 0)!!
        assertTrue(p.unico)
        assertEquals(70, p.izq); assertEquals(-1, p.der); assertEquals(-1, p.caja)
        assertTrue(p.izqCarga); assertTrue(p.izqEnOreja); assertFalse(p.tapaSabida)
        assertTrue(Apple.describir(p).contains("batería 70%"))
        // Al desconectar no se habla de auriculares sueltos.
        assertEquals(listOf(Tipo.DESCONEXION), Logica.alDesconectar(p.copy(t = 1000), 2000))
        // Batería baja: un solo aviso, en plural.
        val (textos, _) = AvisosBateria.evaluar(p.copy(izq = 10, izqCarga = false), EstadoAvisos())
        assertEquals(listOf("Los auriculares tienen poca batería (10 %)"), textos)
    }

    // ---------- estimaciones por modelo ----------

    @Test fun estimacionesPorModelo() {
        assertEquals(270, Estimacion.minutosRestantes(90))           // por defecto, AirPods 2 (5 h)
        assertEquals(240, Estimacion.minutosRestantes(50, 0x2720))   // Pro 3: 8 h
        assertEquals("Unas 2 cargas completas más para ambos auriculares", Estimacion.cargasCaja(60, PRO2))
        assertNull(Estimacion.cargasCaja(60, 0x0E20))                // AirPods Pro: sin dato de cargas
        assertNull(Estimacion.minutosRestantes(50, 0x1220))          // Beats: sin datos
        assertNull(Estimacion.minutosRestantes(50, 0))               // modelo sin saber
    }

    // ---------- aprender el modelo ----------

    @Test fun aprendeConTresVecesSeguidasTapaAbierta() {
        var v = Aprender.Votos()
        var p = Aprender.paso(listOf(cajaAbierta(A2, -45)), true, v, 0); v = p.votos
        assertEquals(0, p.aprendido); assertEquals(1, v.veces)
        p = Aprender.paso(listOf(cajaAbierta(A2, -48)), true, v, 4_000); v = p.votos
        assertEquals(0, p.aprendido); assertEquals(2, v.veces)
        p = Aprender.paso(listOf(cajaAbierta(A2, -50)), true, v, 8_000)
        assertEquals(A2, p.aprendido)
        assertEquals(0, p.votos.veces) // se vacía tras aprender
    }

    @Test fun tambienConUnAuricularPuesto() {
        var v = Aprender.Votos()
        for (t in listOf(0L, 5_000L)) v = Aprender.paso(listOf(puesto(PRO2, -52)), true, v, t).votos
        assertEquals(PRO2, Aprender.paso(listOf(puesto(PRO2, -52)), true, v, 10_000).aprendido)
    }

    @Test fun laMismaTandaNoCuentaDosVeces() {
        var v = Aprender.Votos()
        v = Aprender.paso(listOf(cajaAbierta(A2, -45)), true, v, 0).votos
        v = Aprender.paso(listOf(cajaAbierta(A2, -45)), true, v, 500).votos
        v = Aprender.paso(listOf(cajaAbierta(A2, -45)), true, v, 1_000).votos
        assertEquals(1, v.veces)
    }

    @Test fun sinConectarNoAprende() {
        var v = Aprender.Votos()
        for (t in listOf(0L, 5_000L, 10_000L)) {
            val p = Aprender.paso(listOf(cajaAbierta(A2, -45)), false, v, t)
            assertEquals(0, p.aprendido); v = p.votos
        }
        assertEquals(0, v.veces)
    }

    @Test fun senalFlojaOCajaCerradaNoCuentan() {
        var v = Aprender.Votos()
        v = Aprender.paso(listOf(cajaAbierta(A2, -56)), true, v, 0).votos   // por debajo de -55
        v = Aprender.paso(listOf(cajaCerrada(A2, -40)), true, v, 5_000).votos // tapa cerrada
        assertEquals(0, v.veces)
        assertFalse(Aprender.cuenta(cajaAbierta(0x9920, -40)))              // modelo desconocido
    }

    @Test fun dosModelosCercaEmpiezaDeCero() {
        var v = Aprender.Votos()
        v = Aprender.paso(listOf(cajaAbierta(A2, -45)), true, v, 0).votos
        v = Aprender.paso(listOf(cajaAbierta(A2, -45)), true, v, 4_000).votos
        assertEquals(2, v.veces)
        // Unos ajenos abiertos pegados al móvil a la vez: no se sabe cuál es el tuyo.
        val p = Aprender.paso(listOf(cajaAbierta(A2, -45), cajaAbierta(PRO2, -50)), true, v, 8_000)
        assertEquals(0, p.aprendido); assertEquals(0, p.votos.veces)
    }

    @Test fun otroModeloSeguidoCambiaElCandidato() {
        var v = Aprender.Votos()
        v = Aprender.paso(listOf(cajaAbierta(A2, -45)), true, v, 0).votos
        v = Aprender.paso(listOf(cajaAbierta(A2, -45)), true, v, 4_000).votos
        v = Aprender.paso(listOf(cajaAbierta(PRO2, -45)), true, v, 8_000).votos
        assertEquals(PRO2, v.modelo); assertEquals(1, v.veces)
    }

    @Test fun losVotosCaducan() {
        var v = Aprender.Votos()
        v = Aprender.paso(listOf(cajaAbierta(A2, -45)), true, v, 0).votos
        v = Aprender.paso(listOf(cajaAbierta(A2, -45)), true, v, 4_000).votos
        val p = Aprender.paso(listOf(cajaAbierta(A2, -45)), true, v, 4_000 + Aprender.CADUCA + 1)
        assertEquals(0, p.aprendido); assertEquals(1, p.votos.veces)
    }

    @Test fun anunciosSinCandidatoNoBorranVotos() {
        var v = Aprender.Votos()
        v = Aprender.paso(listOf(cajaAbierta(A2, -45)), true, v, 0).votos
        v = Aprender.paso(listOf(cajaAbierta(A2, -80), cajaAbierta(PRO2, -75)), true, v, 2_000).votos // lejos: no cuentan
        assertEquals(1, v.veces); assertEquals(A2, v.modelo)
    }

    @Test fun cascosCuentanSoloPorSenal() {
        var v = Aprender.Votos()
        val max = Apple.decodificar(anuncio(MAX, 0x00, pilas = 0x08), -50, 0)!!
        for (t in listOf(0L, 5_000L)) v = Aprender.paso(listOf(max), true, v, t).votos
        assertEquals(MAX, Aprender.paso(listOf(max), true, v, 10_000).aprendido)
    }

    // ---------- sin modelo aún: el filtro y el pegado de la v1.3 siguen ----------

    @Test fun sinModeloNoMezclaPorElPegado() {
        val mios = cajaAbierta(A2, -50).copy(dir = "AA")
        val ajenos = cajaAbierta(PRO2, -58).copy(dir = "BB")
        val r1 = Logica.elegir(listOf(mios, ajenos), 0, "", null, 0)
        assertEquals("AA", r1.pods!!.dir)
        // Luego llegan los ajenos algo más fuertes: no cambia (no son 15 dB más).
        val r2 = Logica.elegir(listOf(mios.copy(rssi = -55), ajenos.copy(rssi = -45)), 0, "", r1.pegado, 1_000)
        assertEquals("AA", r2.pods!!.dir)
    }

    @Test fun conModeloSeIgnoranLosDeOtros() {
        val r = Logica.elegir(listOf(cajaAbierta(PRO2, -40).copy(dir = "BB")), A2, "", null, 0)
        assertNull(r.pods); assertEquals(1, r.ajenos)
    }

    // ---------- widget ----------

    @Test fun formaDelWidgetSegunTamano() {
        assertEquals(Widget.Forma.FILA, Widget.forma(300, 70))      // el widget 4x1 de antes
        assertEquals(Widget.Forma.PEQUENO, Widget.forma(150, 150))  // 2x2
        assertEquals(Widget.Forma.ANCHO, Widget.forma(300, 150))    // 4x2
        assertEquals(Widget.Forma.ANCHO, Widget.forma(0, 0))        // sin saber el tamaño
    }

    @Test fun nivelDelAro() {
        assertEquals(0, Widget.nivel(-1))
        assertEquals(5_000, Widget.nivel(50))
        assertEquals(10_000, Widget.nivel(100))
        // Rueda roja por debajo del 20 %, verde el resto (y sin dato, vacía).
        assertTrue(Widget.rojo(19)); assertFalse(Widget.rojo(20)); assertFalse(Widget.rojo(-1))
    }
}
