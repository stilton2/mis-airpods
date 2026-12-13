package es.kalvo.airpods

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Sitio(val id: Long, val t: Long, val lat: Double, val lon: Double, val tipo: Tipo, val precision: Float)
data class Linea(val t: Long, val texto: String)

/** Sitios (ultima semana) y registro de eventos, en una base SQLite pequena. Todo se queda en el movil. */
class Db(ctx: Context) : SQLiteOpenHelper(ctx.applicationContext, "airpods.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE sitios(id INTEGER PRIMARY KEY AUTOINCREMENT, t INTEGER, lat REAL, lon REAL, tipo TEXT, precision REAL)")
        db.execSQL("CREATE TABLE registro(id INTEGER PRIMARY KEY AUTOINCREMENT, t INTEGER, texto TEXT)")
        tablasV2(db)
    }
    override fun onUpgrade(db: SQLiteDatabase, a: Int, b: Int) { if (a < 2) tablasV2(db) }

    /** v1.2: lecturas de batería (gráfica, 60 días) y ratos con los auriculares puestos (tiempo de uso, 60 días). */
    private fun tablasV2(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS pilas(t INTEGER PRIMARY KEY, izq INTEGER, der INTEGER, caja INTEGER, banderas INTEGER)")
        db.execSQL("CREATE TABLE IF NOT EXISTS uso(ini INTEGER PRIMARY KEY, fin INTEGER)")
    }

    @Synchronized fun guardarLectura(l: Lectura) {
        writableDatabase.insertWithOnConflict("pilas", null, ContentValues().apply {
            put("t", l.t); put("izq", l.izq); put("der", l.der); put("caja", l.caja); put("banderas", l.banderas())
        }, SQLiteDatabase.CONFLICT_REPLACE)
        writableDatabase.delete("pilas", "t < ?", arrayOf((l.t - 60 * DIA).toString()))
    }

    @Synchronized fun lecturas(desde: Long): List<Lectura> {
        val l = mutableListOf<Lectura>()
        readableDatabase.query("pilas", null, "t >= ?", arrayOf(desde.toString()), null, null, "t ASC").use { c ->
            while (c.moveToNext()) l += Lectura.de(c.getLong(0), c.getInt(1), c.getInt(2), c.getInt(3), c.getInt(4))
        }
        return l
    }

    @Synchronized fun guardarUso(ini: Long, fin: Long) {
        if (fin <= ini) return
        writableDatabase.insertWithOnConflict("uso", null, ContentValues().apply { put("ini", ini); put("fin", fin) }, SQLiteDatabase.CONFLICT_REPLACE)
        writableDatabase.delete("uso", "fin < ?", arrayOf((fin - 60 * DIA).toString()))
    }

    @Synchronized fun usos(desde: Long): List<Rato> {
        val l = mutableListOf<Rato>()
        readableDatabase.query("uso", null, "fin >= ?", arrayOf(desde.toString()), null, null, "ini ASC").use { c ->
            while (c.moveToNext()) l += Rato(c.getLong(0), c.getLong(1))
        }
        return l
    }

    @Synchronized fun guardarSitio(s: Sitio) {
        writableDatabase.insert("sitios", null, ContentValues().apply {
            put("t", s.t); put("lat", s.lat); put("lon", s.lon); put("tipo", s.tipo.name); put("precision", s.precision)
        })
        borrarViejos(s.t)
    }

    /** Borra lo de mas de una semana. */
    @Synchronized fun borrarViejos(ahora: Long) {
        writableDatabase.delete("sitios", "t < ?", arrayOf((ahora - SEMANA).toString()))
    }

    @Synchronized fun sitios(ahora: Long = System.currentTimeMillis()): List<Sitio> {
        borrarViejos(ahora)
        val l = mutableListOf<Sitio>()
        readableDatabase.query("sitios", null, null, null, null, null, "t DESC").use { c ->
            while (c.moveToNext()) {
                val tipo = runCatching { Tipo.valueOf(c.getString(4)) }.getOrNull() ?: continue
                l += Sitio(c.getLong(0), c.getLong(1), c.getDouble(2), c.getDouble(3), tipo, c.getFloat(5))
            }
        }
        return l
    }

    @Synchronized fun borrarSitios() { writableDatabase.delete("sitios", null, null) }

    @Synchronized fun anotar(texto: String, t: Long = System.currentTimeMillis()) {
        Rastro.i(texto) // v1.3: también al logcat (adb logcat -s MisAirPods)
        val db = writableDatabase
        db.insert("registro", null, ContentValues().apply { put("t", t); put("texto", texto) })
        db.execSQL("DELETE FROM registro WHERE id NOT IN (SELECT id FROM registro ORDER BY id DESC LIMIT 300)")
    }

    @Synchronized fun registro(): List<Linea> {
        val l = mutableListOf<Linea>()
        readableDatabase.query("registro", null, null, null, null, null, "id DESC", "200").use { c ->
            while (c.moveToNext()) l += Linea(c.getLong(1), c.getString(2))
        }
        return l
    }

    companion object {
        const val SEMANA = 7L * 24 * 3600 * 1000
        const val DIA = 24L * 3600 * 1000
        @Volatile private var uno: Db? = null
        fun get(ctx: Context): Db = uno ?: synchronized(this) { uno ?: Db(ctx).also { uno = it } }
    }
}

/** Ajustes y estado que sobreviven entre arranques (SharedPreferences). */
class Estado(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("estado", Context.MODE_PRIVATE)

    var ventanita: Boolean get() = p.getBoolean("ventanita", true); set(v) { p.edit().putBoolean("ventanita", v).apply() }
    var avisosBateria: Boolean get() = p.getBoolean("avisosBateria", true); set(v) { p.edit().putBoolean("avisosBateria", v).apply() }
    var avisoCoche: Boolean get() = p.getBoolean("avisoCoche", true); set(v) { p.edit().putBoolean("avisoCoche", v).apply() }

    var enVehiculo: Boolean get() = p.getBoolean("enVehiculo", false); set(v) { p.edit().putBoolean("enVehiculo", v).apply() }
    var cajaEnVehiculo: Boolean get() = p.getBoolean("cajaEnVehiculo", false); set(v) { p.edit().putBoolean("cajaEnVehiculo", v).apply() }
    var conectado: Boolean get() = p.getBoolean("conectado", false); set(v) { p.edit().putBoolean("conectado", v).apply() }
    var ultimaVentana: Long get() = p.getLong("ultimaVentana", 0); set(v) { p.edit().putLong("ultimaVentana", v).apply() }

    /** Donde se bajo del vehiculo (para fijar «aqui aparcaste» con precision). */
    var salidaT: Long get() = p.getLong("salidaT", 0); set(v) { p.edit().putLong("salidaT", v).apply() }
    var salidaLat: Double get() = Double.fromBits(p.getLong("salidaLat", 0)); set(v) { p.edit().putLong("salidaLat", v.toBits()).apply() }
    var salidaLon: Double get() = Double.fromBits(p.getLong("salidaLon", 0)); set(v) { p.edit().putLong("salidaLon", v.toBits()).apply() }

    var avisos: EstadoAvisos
        get() = EstadoAvisos(p.getBoolean("avCaja", false), p.getBoolean("avIzq", false), p.getBoolean("avDer", false))
        set(v) { p.edit().putBoolean("avCaja", v.caja).putBoolean("avIzq", v.izq).putBoolean("avDer", v.der).apply() }

    /** Ultimo dato visto de «nuestros» AirPods. */
    var ultimo: Pods?
        get() {
            val t = p.getLong("u_t", 0); if (t == 0L) return null
            return Pods(
                t, p.getInt("u_modelo", 0), p.getInt("u_rssi", 0), p.getInt("u_izq", -1), p.getInt("u_der", -1), p.getInt("u_caja", -1),
                p.getBoolean("u_izqC", false), p.getBoolean("u_derC", false), p.getBoolean("u_cajaC", false),
                p.getBoolean("u_izqEC", true), p.getBoolean("u_derEC", true), p.getBoolean("u_izqEO", false), p.getBoolean("u_derEO", false),
                p.getBoolean("u_tapa", false), p.getBoolean("u_inv", false), p.getString("u_hex", "") ?: "",
                mic = p.getInt("u_mic", 0), tapaSabida = p.getBoolean("u_tapaS", true), fuente = p.getString("u_fuente", "BLE") ?: "BLE",
            )
        }
        set(v) {
            if (v == null) { p.edit().remove("u_t").apply(); return }
            p.edit().putLong("u_t", v.t).putInt("u_modelo", v.modelo).putInt("u_rssi", v.rssi)
                .putInt("u_izq", v.izq).putInt("u_der", v.der).putInt("u_caja", v.caja)
                .putBoolean("u_izqC", v.izqCarga).putBoolean("u_derC", v.derCarga).putBoolean("u_cajaC", v.cajaCarga)
                .putBoolean("u_izqEC", v.izqEnCaja).putBoolean("u_derEC", v.derEnCaja)
                .putBoolean("u_izqEO", v.izqEnOreja).putBoolean("u_derEO", v.derEnOreja)
                .putBoolean("u_tapa", v.tapaAbierta).putBoolean("u_inv", v.invertido).putString("u_hex", v.hex)
                .putInt("u_mic", v.mic).putBoolean("u_tapaS", v.tapaSabida).putString("u_fuente", v.fuente).apply()
        }

    // ---------- v1.2 ----------
    private fun b(k: String, def: Boolean) = p.getBoolean(k, def)
    private fun pb(k: String, v: Boolean) = p.edit().putBoolean(k, v).apply()
    private fun l(k: String, def: Long = 0) = p.getLong(k, def)
    private fun pl(k: String, v: Long) = p.edit().putLong(k, v).apply()
    private fun i(k: String, def: Int) = p.getInt(k, def)
    private fun pi(k: String, v: Int) = p.edit().putInt(k, v).apply()
    private fun s(k: String, def: String) = p.getString(k, def) ?: def
    private fun ps(k: String, v: String) = p.edit().putString(k, v).apply()

    /** Dirección Bluetooth de «nuestros» AirPods: así se reconocen aunque se les cambie el nombre. */
    var direccion: String get() = s("direccion", ""); set(v) = ps("direccion", v)
    /** Nombre que dicen los AirPods (mensaje AAP 0x1D) o el del Bluetooth. */
    var nombre: String get() = s("nombre", ""); set(v) = ps("nombre", v)

    /** Doble toque leído de los AirPods (valor crudo, -1 = no se sabe) y cuándo. */
    var dtIzq: Int get() = i("dtIzq", -1); set(v) = pi("dtIzq", v)
    var dtDer: Int get() = i("dtDer", -1); set(v) = pi("dtDer", v)
    var dtT: Long get() = l("dtT"); set(v) = pl("dtT", v)
    /** true si el último valor es el que mandamos nosotros y los AirPods aún no lo han confirmado. */
    var dtPedido: Boolean get() = b("dtPedido", false); set(v) = pb("dtPedido", v)
    /** Orden de los bytes del doble toque al revés (si en los AirPods de verdad sale cambiado). */
    var dtAlReves: Boolean get() = b("dtAlReves", false); set(v) = pb("dtAlReves", v)

    /** Doble toque sin música → abrir asistente. Acciones: ver [Lanzador]. */
    var asistente: Boolean get() = b("asistente", false); set(v) = pb("asistente", v)
    var accionIzq: String get() = s("accionIzq", Lanzador.VOZ); set(v) = ps("accionIzq", v)
    var accionDer: String get() = s("accionDer", Lanzador.VOZ); set(v) = ps("accionDer", v)
    var accionDistinta: Boolean get() = b("accionDistinta", false); set(v) = pb("accionDistinta", v)
    /** Probar a reclamar el doble toque por la conexión directa (ajuste 0x39) para saber qué auricular se toca. */
    var reclamar: Boolean get() = b("reclamar", true); set(v) = pb("reclamar", v)
    /** Ya llegó alguna pulsación por la conexión directa (entonces se sabe izquierdo/derecho). */
    var pulsacionesVistas: Long get() = l("pulsacionesVistas"); set(v) = pl("pulsacionesVistas", v)

    /** Aviso «te dejas la caja» en cualquier sitio. */
    var avisoOlvido: Boolean get() = b("avisoOlvido", true); set(v) = pb("avisoOlvido", v)
    var olvidoAvisadoPara: Long get() = l("olvidoAvisadoPara"); set(v) = pl("olvidoAvisadoPara", v)
    var olvidoLejosDesde: Long get() = l("olvidoLejosDesde"); set(v) = pl("olvidoLejosDesde", v)

    /** Decir quién llama por el auricular. [canalVoz]: 0 música, 1 tono de llamada, 2 llamada. */
    var quienLlama: Boolean get() = b("quienLlama", false); set(v) = pb("quienLlama", v)
    var canalVoz: Int get() = i("canalVoz", 0); set(v) = pi("canalVoz", v)

    /** Tiempo de uso: rato en marcha y aviso por muchas horas seguidas. */
    var usoDesde: Long get() = l("usoDesde"); set(v) = pl("usoDesde", v)
    var usoVisto: Long get() = l("usoVisto"); set(v) = pl("usoVisto", v)
    var seguidoDesde: Long get() = l("seguidoDesde"); set(v) = pl("seguidoDesde", v)
    var ultimoFinUso: Long get() = l("ultimoFinUso"); set(v) = pl("ultimoFinUso", v)
    var avisoUso: Boolean get() = b("avisoUso", true); set(v) = pb("avisoUso", v)
    var umbralUsoMin: Int get() = i("umbralUsoMin", 120); set(v) = pi("umbralUsoMin", v)
    var usoAvisadoPara: Long get() = l("usoAvisadoPara"); set(v) = pl("usoAvisadoPara", v)

    // ---------- v1.3 ----------
    /**
     * Huella del sistema (Build.FINGERPRINT) en la que la conexión directa (AAP) no conecta nunca: a este móvil le falta el
     * arreglo de Bluetooth de Google (marzo 2026; en Samsung llega con One UI 9 / Android 17). Si el sistema se actualiza, la
     * huella cambia y se vuelve a intentar con todos los reintentos.
     */
    var aapSinSoporte: String get() = s("aapSinSoporte", ""); set(v) = ps("aapSinSoporte", v)
    /**
     * Modelo BLE de «tus» AirPods (código de [Apple.MODELOS]); 0 = aún no se sabe (entonces vale cualquiera, con el pegado
     * de [Logica.elegir]). Anuncios de otros modelos se ignoran. v1.4: ya no es fijo; se aprende solo ([Aprender]) o se
     * elige en Detalles. Al pasar de la v1.3 (que solo leía AirPods 2.ª gen.) se conserva 0x0F20 si el último dato era de ese modelo.
     */
    var modeloBle: Int
        get() { migrarModelo(); return i("modelo", 0) }
        set(v) = pi("modelo", v)
    /** De dónde sale [modeloBle]: «auto» (aprendido), «manual» (elegido en Detalles), «v13» (de la versión anterior) o «». */
    var modeloOrigen: String
        get() { migrarModelo(); return s("modeloOrigen", "") }
        set(v) = ps("modeloOrigen", v)

    private fun migrarModelo() {
        if (p.contains("modelo")) return
        val antes = p.contains("u_t") && p.getInt("u_modelo", 0) == 0x0F20
        p.edit().putInt("modelo", if (antes) 0x0F20 else 0).putString("modeloOrigen", if (antes) "v13" else "").apply()
    }

    // ---------- v1.4 ----------
    /** Notificación fija con la batería mientras los AirPods están conectados (si no, una mínima: Android la exige). */
    var notifBateria: Boolean get() = b("notifBateria", true); set(v) = pb("notifBateria", v)
    /** Lo último que se vio mandar al doble toque sin música (botón multimedia) y cuándo. */
    var dtVisto: String get() = s("dtVisto", ""); set(v) = ps("dtVisto", v)
    var dtVistoT: Long get() = l("dtVistoT"); set(v) = pl("dtVistoT", v)
    /**
     * «Decir quién llama»: el tono está silenciado por la app y cómo estaba antes (modo de timbre y volumen).
     * Se guarda para devolverlo aunque la app se cierre a mitad (se mira al arrancar).
     */
    var tonoSilenciado: Boolean get() = b("tonoSilenciado", false); set(v) = pb("tonoSilenciado", v)
    var tonoModoAntes: Int get() = i("tonoModoAntes", -1); set(v) = pi("tonoModoAntes", v)
    var tonoVolAntes: Int get() = i("tonoVolAntes", -1); set(v) = pi("tonoVolAntes", v)
    /** Reconocimiento de actividad tras desconectar: solo si la caja se quedó en el vehículo, como mucho hasta esta hora. */
    var actividadHasta: Long get() = l("actividadHasta"); set(v) = pl("actividadHasta", v)

    /** Última lectura de batería guardada para la gráfica. */
    var lecturaT: Long get() = l("lecturaT"); set(v) = pl("lecturaT", v)

    /** Ultimos valores de bateria conocidos (no se pierden si un anuncio trae «?»). */
    fun pila(clave: String): Int = p.getInt("pila_$clave", -1)
    fun pila(clave: String, v: Int) { if (v >= 0) p.edit().putInt("pila_$clave", v).putLong("pilaT_$clave", System.currentTimeMillis()).apply() }
    fun pilaT(clave: String): Long = p.getLong("pilaT_$clave", 0)

    companion object { fun get(ctx: Context) = Estado(ctx) }
}
