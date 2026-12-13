package es.kalvo.airpods

import org.junit.Assert.*
import org.junit.Test

class LogicaTest {
    /** Anuncio sintetico (no es de ningun aparato real). Estado: 0x20 = no invertido. */
    private fun anuncio(
        modelo: Int = 0x0F20, estado: Int = 0x20, pilas: Int = 0x98, flags: Int = 0x0, caja: Int = 0x7, tapa: Int = 0x00,
    ): ByteArray {
        val b = ByteArray(27)
        b[0] = 0x07; b[1] = 0x19; b[2] = 0x01
        b[3] = (modelo shr 8).toByte(); b[4] = modelo.toByte()
        b[5] = estado.toByte(); b[6] = pilas.toByte(); b[7] = ((flags shl 4) or caja).toByte(); b[8] = tapa.toByte()
        return b
    }

    private fun pods(
        izqEnCaja: Boolean = true, derEnCaja: Boolean = true, izq: Int = 80, der: Int = 80, caja: Int = 80, t: Long = 0,
        izqCarga: Boolean = false, derCarga: Boolean = false, cajaCarga: Boolean = false,
    ) = Pods(t, 0x0F20, -50, izq, der, caja, izqCarga, derCarga, cajaCarga, izqEnCaja, derEnCaja, false, false, true, false, "")

    // ---- decodificar (v1.1: bits de CAPod; estado 0x20 = emite el izquierdo, su pila en el nibble BAJO) ----
    @Test fun bateriasNoInvertido() {
        val p = Apple.decodificar(anuncio(pilas = 0x98, caja = 7), -40, 5)!!
        assertEquals(80, p.izq); assertEquals(90, p.der); assertEquals(70, p.caja)
        assertFalse(p.invertido); assertEquals(0x0F20, p.modelo)
        assertEquals("AirPods (2.ª gen.)", Apple.nombreModelo(p.modelo))
    }

    @Test fun bateriasInvertido() {
        val p = Apple.decodificar(anuncio(estado = 0x00, pilas = 0x98), -40, 5)!!
        assertTrue(p.invertido); assertEquals(90, p.izq); assertEquals(80, p.der)
    }

    @Test fun desconocidoYCien() {
        val p = Apple.decodificar(anuncio(pilas = 0xFA, caja = 0xF), -40, 0)!!
        assertEquals(100, p.izq); assertEquals(-1, p.der); assertEquals(-1, p.caja)
    }

    @Test fun carga() {
        val p = Apple.decodificar(anuncio(flags = 0x5), -40, 0)!! // bit0 = el que emite (izq) + bit2 caja
        assertTrue(p.izqCarga); assertFalse(p.derCarga); assertTrue(p.cajaCarga)
        val q = Apple.decodificar(anuncio(estado = 0x00, flags = 0x1), -40, 0)!! // invertido: emite el derecho
        assertTrue(q.derCarga); assertFalse(q.izqCarga)
    }

    @Test fun enCajaYOreja() {
        // Emite el izquierdo (0x20) y está en la caja (0x40); el otro (derecho) es el principal y está en la oreja (0x02).
        val p = Apple.decodificar(anuncio(estado = 0x20 or 0x40 or 0x02), -40, 0)!!
        assertTrue(p.izqEnCaja); assertFalse(p.derEnCaja); assertTrue(p.derEnOreja); assertFalse(p.izqEnOreja); assertEquals(2, p.mic)
        // Emite el derecho (fuera), el otro en la caja (0x10), el que emite en la oreja (0x02).
        val q = Apple.decodificar(anuncio(estado = 0x10 or 0x02), -40, 0)!!
        assertTrue(q.izqEnCaja); assertFalse(q.derEnCaja); assertTrue(q.derEnOreja); assertEquals(2, q.mic)
        // Los dos en la caja (0x04).
        assertTrue(Apple.decodificar(anuncio(estado = 0x24), -40, 0)!!.todoEnCaja)
    }

    @Test fun tapa() {
        val dentro = 0x20 or 0x40
        assertTrue(Apple.decodificar(anuncio(estado = dentro, tapa = 0x00), -40, 0)!!.tapaAbierta)
        assertFalse(Apple.decodificar(anuncio(estado = dentro, tapa = 0x08), -40, 0)!!.tapaAbierta)
        // Sin auricular dentro de la caja la tapa no se sabe (CAPod: NOT_IN_CASE).
        assertFalse(Apple.decodificar(anuncio(estado = 0x22, tapa = 0x00), -40, 0)!!.tapaSabida)
        // Solo «el otro» dentro (bit4) y emite el de fuera: byte de tapa viejo, no se sabe (CAPod: UNKNOWN).
        assertFalse(Apple.decodificar(anuncio(estado = 0x30, tapa = 0x00), -40, 0)!!.tapaSabida)
    }

    @Test fun noEsAirPods() {
        assertNull(Apple.decodificar(ByteArray(27) { 0x10 }, -40, 0))
        assertNull(Apple.decodificar(byteArrayOf(0x07, 0x01), -40, 0))
    }

    // ---- sitio de la caja ----
    @Test fun sacarFueraDeVehiculoGuardaSitio() {
        val s = Logica.alCambiar(pods(), pods(izqEnCaja = false), enVehiculo = false, cajaEnVehiculo = false)
        assertEquals(listOf(Tipo.CAJA_SACADA), s.sitios); assertFalse(s.cajaEnVehiculo)
    }

    @Test fun sacarEnVehiculoMarcaCajaEnVehiculo() {
        val s = Logica.alCambiar(pods(), pods(derEnCaja = false), enVehiculo = true, cajaEnVehiculo = false)
        assertTrue(s.sitios.isEmpty()); assertTrue(s.cajaEnVehiculo)
    }

    @Test fun guardarGuardaSitio() {
        val s = Logica.alCambiar(pods(izqEnCaja = false), pods(), false, false)
        assertEquals(listOf(Tipo.CAJA_GUARDADA), s.sitios)
    }

    @Test fun sinCambioNoHaceNada() {
        val s = Logica.alCambiar(pods(izqEnCaja = false), pods(izqEnCaja = false, izq = 70), false, true)
        assertTrue(s.sitios.isEmpty()); assertTrue(s.cajaEnVehiculo)
        assertTrue(Logica.alCambiar(null, pods(), false, false).sitios.isEmpty())
    }

    // ---- vehiculo -> andar ----
    @Test fun aparcarConAuricularPuestoAvisa() {
        val s = Logica.alAndar(true, pods(izqEnCaja = false))
        assertEquals(listOf(Tipo.APARCADO), s.sitios); assertTrue(s.avisoCoche); assertFalse(s.cajaEnVehiculo)
    }

    @Test fun aparcarConTodoEnCajaNoAvisa() {
        val s = Logica.alAndar(true, pods())
        assertEquals(listOf(Tipo.APARCADO), s.sitios); assertFalse(s.avisoCoche)
    }

    @Test fun andarSinCajaEnVehiculoNoHaceNada() {
        val s = Logica.alAndar(false, pods(izqEnCaja = false))
        assertTrue(s.sitios.isEmpty()); assertFalse(s.avisoCoche)
    }

    @Test fun recorridoCompleto() {
        // En el coche: saca un auricular -> la caja va en el vehiculo -> baja andando -> sitio + aviso.
        val sacado = pods(izqEnCaja = false)
        val a = Logica.alCambiar(pods(), sacado, enVehiculo = true, cajaEnVehiculo = false)
        assertTrue(a.cajaEnVehiculo)
        val b = Logica.alAndar(a.cajaEnVehiculo, sacado)
        assertTrue(b.avisoCoche); assertEquals(Tipo.APARCADO, b.sitios.single())
    }

    // ---- desconexion ----
    @Test fun desconexionSegunQueAuricularEstaFuera() {
        assertEquals(listOf(Tipo.POD_IZQ), Logica.alDesconectar(pods(izqEnCaja = false, t = 1000), 2000))
        assertEquals(listOf(Tipo.POD_DER), Logica.alDesconectar(pods(derEnCaja = false, t = 1000), 2000))
        assertEquals(listOf(Tipo.POD_AMBOS), Logica.alDesconectar(pods(false, false, t = 1000), 2000))
        assertEquals(listOf(Tipo.DESCONEXION), Logica.alDesconectar(pods(t = 1000), 2000))
    }

    @Test fun desconexionConDatoViejoOSinDato() {
        assertEquals(listOf(Tipo.DESCONEXION), Logica.alDesconectar(null, 0))
        assertEquals(listOf(Tipo.DESCONEXION), Logica.alDesconectar(pods(izqEnCaja = false, t = 0), Logica.EDAD_MAX + 1))
    }

    // ---- avisos de bateria ----
    @Test fun avisoCajaUnaVezPorBajada() {
        var e = EstadoAvisos()
        var (t, e2) = AvisosBateria.evaluar(pods(caja = 19), e); e = e2
        assertEquals(1, t.size)
        for (c in listOf(19, 15, 10)) { val r = AvisosBateria.evaluar(pods(caja = c), e); assertTrue(r.first.isEmpty()); e = r.second }
        e = AvisosBateria.evaluar(pods(caja = 25), e).second   // aun no rearma
        assertTrue(AvisosBateria.evaluar(pods(caja = 15), e).first.isEmpty())
        e = AvisosBateria.evaluar(pods(caja = 40), e).second   // rearma
        assertEquals(1, AvisosBateria.evaluar(pods(caja = 10), e).first.size)
    }

    @Test fun avisoAuricularSoloSiSeLleva() {
        val enCaja = AvisosBateria.evaluar(pods(izq = 10), EstadoAvisos())
        assertTrue(enCaja.first.isEmpty())
        val puesto = AvisosBateria.evaluar(pods(izqEnCaja = false, izq = 10), enCaja.second)
        assertEquals(1, puesto.first.size); assertTrue(puesto.first[0].contains("izquierdo"))
        assertTrue(AvisosBateria.evaluar(pods(izqEnCaja = false, izq = 9), puesto.second).first.isEmpty())
    }

    @Test fun noAvisaSiCarga() {
        assertTrue(AvisosBateria.evaluar(pods(caja = 5, cajaCarga = true), EstadoAvisos()).first.isEmpty())
        assertTrue(AvisosBateria.evaluar(pods(izqEnCaja = false, izq = 5, izqCarga = true), EstadoAvisos()).first.isEmpty())
    }

    @Test fun elegirNuestros() {
        val lejos = pods().copy(rssi = -85); val cerca = pods().copy(rssi = -50); val medio = pods().copy(rssi = -60)
        assertEquals(cerca, Logica.elegirNuestros(listOf(lejos, medio, cerca), false))
        assertNull(Logica.elegirNuestros(listOf(lejos), false))        // sin conectar: solo muy cerca
        assertEquals(lejos, Logica.elegirNuestros(listOf(lejos), true)) // conectados: se admite mas lejos
        assertNull(Logica.elegirNuestros(emptyList(), true))
    }

    @Test fun hace() {
        assertEquals("ahora", haceTexto(30_000)); assertEquals("hace 5 min", haceTexto(5 * 60_000L))
        assertEquals("hace 2 h", haceTexto(2 * 3600_000L)); assertEquals("hace 3 d", haceTexto(3 * 86400_000L))
    }
}
