package es.kalvo.airpods

import android.content.BroadcastReceiver
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/** La interfaz mira esto para repintarse cuando entra un dato nuevo (mismo proceso). */
object Cambios { val version = MutableStateFlow(0); fun avisar() { version.value++ } }

/** Lo que hacen los receptores: decidir con [Logica], guardar sitios, avisar. Siempre en un hilo de fondo. */
object Motor {
    private val lock = Any()

    /** Ejecuta [trabajo] fuera del hilo principal manteniendo vivo el receptor. */
    fun enSegundoPlano(receptor: BroadcastReceiver, trabajo: () -> Unit) {
        val pr = receptor.goAsync()
        Thread {
            try { trabajo() } catch (_: Throwable) { } finally { pr.finish() }
        }.start()
    }

    /** Hora del último dato AAP (en memoria). Mientras sea reciente, AAP manda sobre BLE, como en CAPod (PodDevice.kt). */
    @Volatile private var ultimoAapT = 0L
    /** Tras conectar los AirPods, la primera batería por AAP enseña la ventanita (la tapa se acaba de abrir). */
    @Volatile var ventanaPendiente = false

    /** v1.3: a qué AirPods nos pegamos (en memoria) y cuántos anuncios ajenos se han descartado (diagnóstico). */
    @Volatile private var pegado: Logica.Pegado? = null
    @Volatile var ajenos = 0; private set
    @Volatile var resueltos = 0; private set

    /** v1.4: votos para aprender el modelo de «tus» AirPods (en memoria; solo mientras no se sabe). */
    @Volatile private var votos = Aprender.Votos()
    /** Para la pantalla: cuántos votos lleva el aprendizaje del modelo (0..[Aprender.VECES]). */
    val votosModelo get() = votos.veces

    /** v1.4: elegido a mano en Detalles (o 0 = «Detectar»: se vuelve a aprender). */
    fun elegirModelo(ctx: Context, codigo: Int) {
        val e = Estado.get(ctx)
        synchronized(lock) {
            votos = Aprender.Votos()
            pegado = null
            e.modeloBle = codigo
            e.modeloOrigen = if (codigo == 0) "" else "manual"
        }
        Db.get(ctx).anotar(if (codigo == 0) "Modelo: a detectar de nuevo" else "Modelo elegido a mano: ${Apple.nombreModelo(codigo)}")
        Widget.actualizar(ctx)
        Cambios.avisar()
    }

    fun anuncios(ctx: Context, lista: List<Pods>) {
        val e = Estado.get(ctx)
        if (e.modeloBle == 0) synchronized(lock) {
            val antes = votos.veces
            val paso = Aprender.paso(lista, e.conectado, votos, System.currentTimeMillis())
            votos = paso.votos
            if (paso.aprendido != 0) {
                e.modeloBle = paso.aprendido; e.modeloOrigen = "auto"; pegado = null
                Db.get(ctx).anotar("Modelo aprendido: ${Apple.nombreModelo(paso.aprendido)}")
                Widget.actualizar(ctx)
            }
            if (paso.aprendido != 0 || votos.veces != antes) Cambios.avisar()
        }
        val el = synchronized(lock) {
            val antes = pegado
            val r = Logica.elegir(lista, e.modeloBle, e.direccion, antes, System.currentTimeMillis())
            pegado = r.pegado
            if (r.ajenos > 0) { if (ajenos == 0) Rastro.i("BLE: descarto anuncios de otros AirPods (otro modelo)"); ajenos += r.ajenos }
            if (r.pods != null && e.direccion.isNotEmpty() && r.pods.dir.equals(e.direccion, ignoreCase = true)) {
                if (resueltos == 0) Db.get(ctx).anotar("BLE: el móvil reconoce la dirección de tus AirPods: sin mezclas con otros")
                resueltos++
            }
            if (r.pods != null && r.pegado?.dir != antes?.dir) Rastro.i("BLE: elijo unos AirPods (señal ${r.pods.rssi}); los demás se ignoran")
            r
        }
        val p = el.pods ?: return
        synchronized(lock) {
            val prev = e.ultimo
            val aapVivo = prev != null && prev.fuente == "AAP" && System.currentTimeMillis() - ultimoAapT < 60_000
            // Con AAP vivo, del anuncio solo se toma la tapa (AAP no la da) y la señal; el resto sigue siendo de AAP.
            val nuevo = if (aapVivo) prev!!.copy(
                t = p.t, rssi = p.rssi, hex = p.hex,
                tapaAbierta = if (p.tapaSabida) p.tapaAbierta else prev.tapaAbierta, tapaSabida = p.tapaSabida || prev.tapaSabida,
            ) else p
            alDato(ctx, nuevo, e)
        }
    }

    /** Llega un paquete AAP (hilo de la conexión). */
    fun datoAap(ctx: Context, d: Aap.Dato, principalEs: Int) {
        val e = Estado.get(ctx)
        synchronized(lock) {
            val prev = e.ultimo
            val nuevo = Aap.aplicar(prev, d, principalEs, System.currentTimeMillis()) ?: return
            ultimoAapT = nuevo.t
            // Si el último anuncio es viejo, su tapa ya no vale.
            val q = if (prev == null || nuevo.t - prev.t > 5 * 60_000) nuevo.copy(tapaSabida = false) else nuevo
            alDato(ctx, q, e)
            if (ventanaPendiente && d.mensaje == Aap.MSG_BATERIA) {
                ventanaPendiente = false
                val u = e.ultimo ?: return
                if (u.izqEnCaja || u.derEnCaja) ventanita(ctx, u, e)
            }
        }
    }

    private fun ventanita(ctx: Context, p: Pods, e: Estado) {
        if (!e.ventanita || p.t - e.ultimaVentana < 20_000) return
        e.ultimaVentana = p.t
        Avisos.ventanita(ctx, p)
    }

    private fun alDato(ctx: Context, nuevo: Pods, e: Estado) {
        val db = Db.get(ctx)
        val prev = e.ultimo
        // Si el dato trae «?» en una pila, se queda con la ultima conocida.
        val p = if (prev == null) nuevo else nuevo.copy(
            izq = if (nuevo.izq < 0) prev.izq else nuevo.izq,
            der = if (nuevo.der < 0) prev.der else nuevo.der,
            caja = if (nuevo.caja < 0) prev.caja else nuevo.caja,
            mic = if (nuevo.mic == 0) prev.mic else nuevo.mic,
        )
        guardarLectura(ctx, p)
        alUso(ctx, p, e)
        fun igual(a: Pods, b: Pods) = a.copy(t = 0, rssi = 0, hex = "", fuente = "") == b.copy(t = 0, rssi = 0, hex = "", fuente = "")
        if (prev != null && igual(prev, p)) {
            // Mismo dato: solo se refresca la hora (cada 10 s como mucho; el widget, cada minuto).
            if (p.t - prev.t >= 10_000) { e.ultimo = p; Cambios.avisar() }
            if (p.t - prev.t >= 10_000 && p.t / 60_000 != prev.t / 60_000) Widget.actualizar(ctx)
            return
        }
        e.ultimo = p
        db.anotar("Dato: " + Apple.describir(p) + if (p.fuente == "BLE") " (señal ${p.rssi})" else "", p.t)

        val s = Logica.alCambiar(prev, p, e.enVehiculo, e.cajaEnVehiculo)
        if (s.cajaEnVehiculo != e.cajaEnVehiculo) {
            e.cajaEnVehiculo = s.cajaEnVehiculo
            db.anotar(if (s.cajaEnVehiculo) "La caja va en el vehículo" else "La caja ya no va en el vehículo")
        }
        s.sitios.forEach { guardarSitio(ctx, it) }

        if (e.avisosBateria) {
            val (textos, nuevoEstado) = AvisosBateria.evaluar(p, e.avisos)
            e.avisos = nuevoEstado
            textos.forEach {
                val id = when { it.contains("caja") -> 21; it.contains("izquierdo") -> 22; else -> 23 }
                Avisos.notificar(ctx, Avisos.CANAL_BATERIA, id, "Batería baja", it)
            }
        } else e.avisos = AvisosBateria.evaluar(p, e.avisos).second

        // Ventanita por anuncio BLE: la tapa pasa a abierta (solo si el anuncio la sabe) y la caja está cerca.
        val tapaSeAbre = p.tapaSabida && p.tapaAbierta && p.fuente == "BLE" &&
            (prev == null || !prev.tapaSabida || !prev.tapaAbierta || p.t - prev.t > 5 * 60_000)
        if (tapaSeAbre && p.rssi >= -65) ventanita(ctx, p, e)
        Widget.actualizar(ctx)
        Vigia.actualizar(ctx, p)
        Seguimiento.revisar(ctx)
        Cambios.avisar()
    }

    // ---------- v1.2 ----------

    @Volatile private var ultimaLectura: Lectura? = null

    /** Gráfica de batería: guarda la lectura si cambia algo (o cada 15 min si no). */
    private fun guardarLectura(ctx: Context, p: Pods) {
        val l = Lectura.de(p)
        if (!Historial.guardar(ultimaLectura, l)) return
        ultimaLectura = l
        runCatching { Db.get(ctx).guardarLectura(l) }
    }

    private fun puesto(p: Pods?, e: Estado) = e.conectado && p != null && (p.izqEnOreja || p.derEnOreja)

    /** Tiempo de uso: abre o cierra el rato con los auriculares puestos. */
    private fun alUso(ctx: Context, p: Pods, e: Estado) {
        val puesto = puesto(p, e)
        // Si la app se cerró con un rato abierto, se cierra donde se vio puesto por última vez (no se cuenta el hueco).
        if (e.usoDesde > 0 && p.t - e.usoVisto > 10 * 60_000) aplicarUso(ctx, e, false, maxOf(e.usoVisto, e.usoDesde) + 60_000)
        if (puesto) e.usoVisto = p.t
        aplicarUso(ctx, e, puesto, p.t)
    }

    private fun aplicarUso(ctx: Context, e: Estado, puesto: Boolean, t: Long) {
        val paso = Uso.alCambiar(puesto, t, e.usoDesde, e.seguidoDesde, e.ultimoFinUso)
        if (paso.usoDesde == e.usoDesde && paso.seguidoDesde == e.seguidoDesde && paso.ultimoFin == e.ultimoFinUso) return
        e.usoDesde = paso.usoDesde; e.seguidoDesde = paso.seguidoDesde; e.ultimoFinUso = paso.ultimoFin
        paso.guardar?.let { Db.get(ctx).guardarUso(it.ini, it.fin) }
    }

    /** Cada minuto desde [Vigia]: aviso de muchas horas seguidas y la vigilancia de ubicación. */
    fun cadaMinuto(ctx: Context) {
        val e = Estado.get(ctx)
        val ahora = System.currentTimeMillis()
        val puesto = puesto(e.ultimo, e)
        if (e.avisoUso && Uso.debeAvisar(puesto, e.seguidoDesde, ahora, e.umbralUsoMin, e.usoAvisadoPara)) {
            e.usoAvisadoPara = e.seguidoDesde
            Avisos.notificar(ctx, Avisos.CANAL_USO, 50, "Muchas horas con los AirPods",
                "Llevas ${Uso.texto(ahora - e.seguidoDesde)} seguidas con los AirPods puestos. Descansa un rato los oídos.")
            Db.get(ctx).anotar("Aviso: muchas horas seguidas con los auriculares")
        }
        Seguimiento.revisar(ctx)
    }

    /** Llega una ubicación mientras llevas un auricular: ¿se ha quedado atrás la caja? */
    fun posicion(ctx: Context, pos: Pos, rapido: Boolean = false) {
        val e = Estado.get(ctx); val db = Db.get(ctx)
        synchronized(lock) {
            val sitio = db.sitios().firstOrNull { it.tipo.esCaja }
            val u = e.ultimo
            val s = CajaOlvidada.evaluar(CajaOlvidada.Entrada(
                caja = sitio?.let { CajaOlvidada.Caja(it.t, it.lat, it.lon, it.precision) }, pos = pos,
                ahora = System.currentTimeMillis(), conectado = e.conectado,
                algunoEnOreja = u != null && (u.izqEnOreja || u.derEnOreja), todoEnCaja = u?.todoEnCaja ?: true,
                enVehiculo = e.enVehiculo || rapido, cajaEnVehiculo = e.cajaEnVehiculo,
                avisadoPara = e.olvidoAvisadoPara, lejosDesde = e.olvidoLejosDesde,
            ))
            e.olvidoLejosDesde = s.lejosDesde
            e.olvidoAvisadoPara = s.avisadoPara
            if (s.aviso && e.avisoOlvido) {
                Avisos.notificar(ctx, Avisos.CANAL_CAJA, 11, "¿Te dejas la caja de los AirPods?", CajaOlvidada.texto(s.metros), abrirMapa = true)
                db.anotar("Aviso: te dejas la caja (a ${s.metros} m)")
            }
        }
    }

    fun guardarSitio(ctx: Context, tipo: Tipo, pos: Pos? = null) {
        val db = Db.get(ctx)
        val q = pos ?: Ubicacion.ahora(ctx)
        if (q == null) { db.anotar("${tipo.texto}: sin ubicación (no se guardó el sitio)"); return }
        db.guardarSitio(Sitio(0, System.currentTimeMillis(), q.lat, q.lon, tipo, q.precision))
        db.anotar("Sitio guardado: ${tipo.texto} (±${q.precision.toInt()} m)")
        Cambios.avisar()
    }

    /** Se conecta o desconecta un AirPods (ACL). */
    fun conexion(ctx: Context, conectado: Boolean) {
        val e = Estado.get(ctx); val db = Db.get(ctx)
        synchronized(lock) {
            e.conectado = conectado
            if (conectado) ventanaPendiente = true
            db.anotar(if (conectado) "AirPods conectados al móvil" else "AirPods desconectados del móvil")
            if (!conectado) {
                Logica.alDesconectar(e.ultimo, System.currentTimeMillis()).forEach { guardarSitio(ctx, it) }
                // Tiempo de uso: el rato acaba cuando se vio puesto por última vez (no al desconectar horas después).
                if (e.usoDesde > 0) aplicarUso(ctx, e, false, minOf(System.currentTimeMillis(), maxOf(e.usoVisto, e.usoDesde) + 60_000))
            }
        }
        Widget.actualizar(ctx)   // v1.4.1: color del widget según conectados o no
        Cambios.avisar()
    }

    /** Transicion de actividad. [tipo]: IN_VEHICLE=0 WALKING=7, [entra]: true=ENTER. */
    fun actividad(ctx: Context, tipo: Int, entra: Boolean) {
        val e = Estado.get(ctx); val db = Db.get(ctx)
        synchronized(lock) {
            val ahora = System.currentTimeMillis()
            when {
                tipo == 0 && entra -> { e.enVehiculo = true; db.anotar("Actividad: entras en vehículo") }
                tipo == 0 -> {
                    e.enVehiculo = false; e.salidaT = ahora
                    db.anotar("Actividad: sales del vehículo")
                    Ubicacion.ahora(ctx)?.let { e.salidaLat = it.lat; e.salidaLon = it.lon }
                }
                entra -> { // empieza a andar
                    val venia = e.enVehiculo || ahora - e.salidaT < 10 * 60_000
                    e.enVehiculo = false
                    db.anotar("Actividad: andando" + if (venia && e.cajaEnVehiculo) " (la caja iba en el vehículo)" else "")
                    if (!venia) return
                    val s = Logica.alAndar(e.cajaEnVehiculo, e.ultimo)
                    e.cajaEnVehiculo = s.cajaEnVehiculo
                    val reciente = ahora - e.salidaT < 10 * 60_000 && (e.salidaLat != 0.0 || e.salidaLon != 0.0)
                    val pos = if (reciente) Pos(e.salidaLat, e.salidaLon, 0f) else null
                    s.sitios.forEach { guardarSitio(ctx, it, pos) }
                    // El aviso «te dejas la caja» no repite lo del coche: ese sitio ya está avisado.
                    if (s.avisoCoche) db.sitios().firstOrNull { it.tipo.esCaja }?.let { e.olvidoAvisadoPara = it.t }
                    if (s.avisoCoche && e.avisoCoche) {
                        Avisos.notificar(ctx, Avisos.CANAL_CAJA, 10, "AirPods", "La caja de los AirPods se ha quedado en el coche", abrirMapa = true)
                    }
                }
            }
        }
        Cambios.avisar()
    }
}
