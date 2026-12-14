package es.kalvo.airpods

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioTrack
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent

/**
 * v1.2: qué abrir con el doble toque cuando no suena nada. Cada acción es un texto guardado en [Estado.accionIzq]/[accionDer]:
 *  - [VOZ]: el asistente de voz del móvil (`ACTION_VOICE_COMMAND`, lo mismo que abre Android con los auriculares; CAPod igual).
 *  - `act:<acción>|<paquete>|<clase>`: una app concreta que responde a `VOICE_COMMAND` o `ASSIST` (Google, Gemini…).
 *  - `app:<paquete>`: cualquier app instalada (se abre como desde el icono).
 *  - [MUSICA]: seguir con la música (manda «reproducir» a la última app de música).
 *  - [NADA].
 */
object Lanzador {
    const val VOZ = "voz"
    const val MUSICA = "musica"
    const val NADA = "nada"
    private const val GEMINI = "com.google.android.apps.bard"
    /** App de Google: con VOICE_COMMAND y solo el paquete abre Gemini ya escuchando (FloatyActivity). Probado en el S24 2026-12-11. */
    private const val GOOGLE = "com.google.android.googlequicksearchbox"
    private val ACCIONES = listOf(Intent.ACTION_VOICE_COMMAND, Intent.ACTION_ASSIST, "android.intent.action.VOICE_ASSIST")

    data class Opcion(val id: String, val texto: String, val sub: String)

    /** Las opciones fijas + las apps de asistente que hay en el móvil. «Otra app» se elige aparte. */
    fun opciones(ctx: Context): List<Opcion> {
        val pm = ctx.packageManager
        val l = mutableListOf(Opcion(VOZ, "Asistente de voz del móvil", "Abre Gemini (o el asistente de Google)"))
        val vistos = mutableSetOf<String>()
        for (a in ACCIONES) {
            val r = runCatching { pm.queryIntentActivities(Intent(a), 0) }.getOrDefault(emptyList())
            for (ri in r) {
                val ai = ri.activityInfo ?: continue
                val clave = ai.packageName + "/" + ai.name
                if (!vistos.add(clave)) continue
                val etiqueta = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(ai.packageName)
                l += Opcion("act:$a|${ai.packageName}|${ai.name}", etiqueta, when (a) {
                    Intent.ACTION_VOICE_COMMAND -> "Por voz"; Intent.ACTION_ASSIST -> "Asistente"; else -> "Asistente por voz" })
            }
        }
        if (pm.getLaunchIntentForPackage(GEMINI) != null && l.none { it.id.contains(GEMINI) }) {
            l += Opcion("app:$GEMINI", "Gemini", "Abre la app de Gemini")
        }
        l += Opcion(MUSICA, "Seguir con la música", "Reanuda la última app de música")
        l += Opcion(NADA, "Nada", "El doble toque no hace nada sin música")
        return l
    }

    /** Texto corto de una acción guardada. */
    fun texto(ctx: Context, id: String): String = when {
        id == VOZ -> "Asistente de voz del móvil"
        id == MUSICA -> "Seguir con la música"
        id == NADA -> "Nada"
        id.startsWith("app:") -> etiquetaApp(ctx, id.removePrefix("app:"))
        id.startsWith("act:") -> opciones(ctx).firstOrNull { it.id == id }?.texto ?: etiquetaApp(ctx, id.split("|").getOrElse(1) { "" })
        else -> id
    }

    private fun etiquetaApp(ctx: Context, pkg: String) = runCatching {
        ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    fun intent(ctx: Context, id: String): Intent? = when {
        // v1.3.1: sin paquete Android pregunta (Google / Home Assistant…); con la pantalla exacta guardada Google abría
        // HandsFreeActivity, que se cierra sola. Con solo el paquete, Google elige su pantalla actual (Gemini escuchando).
        // v1.4.1: desde segundo plano (doble toque) la ventanita de Google se cerraba sola y no se veía nada; abrir la app de
        // Gemini sí funciona. Si no está Gemini, el camino de antes (VOICE_COMMAND a Google, o el que elija Android).
        id == VOZ -> ctx.packageManager.getLaunchIntentForPackage(GEMINI) ?: Intent(Intent.ACTION_VOICE_COMMAND).let { v ->
            val g = Intent(v).setPackage(GOOGLE)
            if (resuelve(ctx, g)) g else v
        }
        id.startsWith("app:") -> ctx.packageManager.getLaunchIntentForPackage(id.removePrefix("app:"))
        id.startsWith("act:") -> id.removePrefix("act:").split("|").takeIf { it.size == 3 }?.let { (a, p, c) ->
            Intent(a).setPackage(p).takeIf { resuelve(ctx, it) } ?: Intent(a).setClassName(p, c)
        }
        else -> null
    }?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun resuelve(ctx: Context, i: Intent) =
        runCatching { ctx.packageManager.queryIntentActivities(i, 0).isNotEmpty() }.getOrDefault(false)

    /**
     * Abre la acción. Desde segundo plano Android 14–16 solo deja abrir pantallas a apps con «mostrar encima» (ya lo tiene
     * la app para la ventanita). Si no hay ese permiso o el sistema lo bloquea, sale una notificación para abrirlo con un toque.
     */
    fun lanzar(ctx: Context, id: String): Boolean {
        val db = Db.get(ctx)
        when (id) {
            NADA -> return true
            MUSICA -> { Botones.seguirMusica(ctx); return true }
        }
        val i = intent(ctx, id) ?: run { db.anotar("Doble toque: no encuentro «${texto(ctx, id)}»"); return false }
        if (!Settings.canDrawOverlays(ctx)) db.anotar("Doble toque: sin «mostrar encima», Android puede no dejar abrirlo")
        return runCatching { ctx.startActivity(i); db.anotar("Doble toque: abro «${texto(ctx, id)}»"); true }.getOrElse {
            db.anotar("Doble toque: no pude abrir (${it.javaClass.simpleName}), te dejo una notificación")
            val pi = PendingIntent.getActivity(ctx, 40, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            Avisos.notificarCon(ctx, Avisos.CANAL_CAJA, 40, "Doble toque", "Toca para abrir ${texto(ctx, id)}", pi, caduca = 15_000)
            false
        }
    }
}

/**
 * v1.2: doble toque sin nada sonando → acción propia (asistente). Dos vías, a la vez, y se queda la que funcione:
 *  1. **Conexión directa (AAP)**: con nada sonando se «reclama» el doble toque (ajuste 0x39, como CAPod en los modelos con tallo).
 *     Si los AirPods 2 lo entienden, dejan de hacer su acción y mandan la pulsación con el auricular (izquierdo/derecho).
 *     Al sonar música se suelta. Si no lo entienden, no pasa nada.
 *  2. **Botones multimedia**: una sesión multimedia propia que solo recibe los botones cuando no suena nada. Android manda los
 *     botones a la última app que sonó; por eso, tras [ESPERA] en silencio, la app suena 0,3 s de silencio para ser «la última».
 *     Cuando otra app pone música, pasa a ser ella la que los recibe (no se roban los botones a la música).
 *     Por esta vía solo se sabe qué auricular fue si cada uno tiene una acción distinta (p. ej. izq. pausa, der. siguiente).
 * Funciona si el doble toque está en «Reproducir o pausar», «Siguiente» o «Anterior»; en «Asistente» los AirPods ya abren
 * el asistente de Android directamente (siempre, también con música).
 */
object Botones {
    const val ESPERA = 15_000L
    private val h = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var sesion: MediaSession? = null
    private var am: AudioManager? = null
    @Volatile private var nuestroSonidoHasta = 0L
    @Volatile private var reclamado = false
    @Volatile var dueno = false; private set
    @Volatile var ultimo = ""; private set
    private var ultimaPulsacion = 0L

    private val escucha = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) { h.removeCallbacks(evaluar); h.postDelayed(evaluar, 700) }
    }
    private val evaluar = Runnable { revisar() }
    private val tomar = Runnable { tomarBotones() }

    fun activo() = sesion != null

    /** Desde el servicio [Vigia], en el hilo principal. */
    fun iniciar(ctx: Context) {
        val c = ctx.applicationContext
        if (!Estado.get(c).asistente) { parar(c); return }
        if (sesion != null) { revisar(); return }
        app = c
        am = c.getSystemService(AudioManager::class.java)
        sesion = MediaSession(c, "MisAirPods").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onMediaButtonEvent(i: Intent): Boolean {
                    @Suppress("DEPRECATION") val k = i.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return false
                    if (k.action != KeyEvent.ACTION_DOWN || k.repeatCount != 0) return true
                    alTecla(k.keyCode)
                    return true
                }
            }, h)
            setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 0, 0f)
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS).build())
        }
        am?.registerAudioPlaybackCallback(escucha, h)
        Db.get(c).anotar("Doble toque sin música: en marcha")
        revisar()
    }

    fun parar(ctx: Context) {
        h.removeCallbacks(tomar); h.removeCallbacks(evaluar)
        runCatching { am?.unregisterAudioPlaybackCallback(escucha) }
        soltarReclamo()
        sesion?.let { runCatching { it.isActive = false; it.release() }; Db.get(ctx).anotar("Doble toque sin música: parado") }
        sesion = null; dueno = false
    }

    private fun suenaOtra(): Boolean = (am?.isMusicActive == true) && SystemClock.elapsedRealtime() > nuestroSonidoHasta

    /** Algo empieza o deja de sonar. */
    fun revisar() {
        val c = app ?: return
        if (sesion == null) return
        if (suenaOtra()) {
            h.removeCallbacks(tomar)
            if (dueno) { dueno = false; ultimo = "Suena música: los botones son de esa app" }
            soltarReclamo()
        } else {
            reclamar(c)
            if (!dueno) { h.removeCallbacks(tomar); h.postDelayed(tomar, ESPERA) }
        }
        Cambios.avisar()
    }

    /** Con la conexión directa lista (la llama [AapConexion]). */
    fun alConectarAap(ctx: Context) { reclamado = false; h.post { if (sesion != null && !suenaOtra()) reclamar(ctx.applicationContext) } }

    private fun reclamar(ctx: Context) {
        if (reclamado || !Estado.get(ctx).reclamar) return
        if (AapConexion.mandar(Aap.reclamarPulsaciones(0x02), "reclamar doble toque (0x39)")) reclamado = true
    }

    /** Deja de reclamar el doble toque (al apagar la opción en Diagnóstico). */
    fun soltar() = soltarReclamo()

    private fun soltarReclamo() {
        if (!reclamado) return
        AapConexion.mandar(Aap.reclamarPulsaciones(0x00), "soltar doble toque (0x39)")
        reclamado = false
    }

    /** Suena 0,3 s de silencio para que Android mande los botones a esta app (la última que sonó). */
    private fun tomarBotones() {
        val s = sesion ?: return
        if (suenaOtra()) return
        s.isActive = true
        nuestroSonidoHasta = SystemClock.elapsedRealtime() + 2_000
        Thread {
            runCatching {
                val frec = 16_000; val n = frec * 3 / 10
                val pista = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(frec).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(n * 2).build()
                pista.write(ShortArray(n), 0, n)
                pista.play(); Thread.sleep(600); pista.stop(); pista.release()
            }
        }.start()
        dueno = true; ultimo = "Sin música: el doble toque es para el asistente"
        Cambios.avisar()
    }

    /** Llega un botón multimedia a nuestra sesión (solo pasa cuando no suena nada). */
    private fun alTecla(codigo: Int) {
        val c = app ?: return
        val e = Estado.get(c)
        if (suenaOtra()) return
        val toque = when (codigo) {
            KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> Aap.Toque.PAUSA
            KeyEvent.KEYCODE_MEDIA_NEXT -> Aap.Toque.SIGUIENTE
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> Aap.Toque.ANTERIOR
            else -> return
        }
        // v1.3: sin conexión directa no se puede leer el ajuste; al menos se apunta lo que se ve mandar al doble toque.
        e.dtVisto = toque.texto; e.dtVistoT = System.currentTimeMillis()
        Rastro.i("Doble toque sin música: llega «${toque.texto}»")
        val auricular = QueAuricular.porTecla(toque, Aap.Toque.de(e.dtIzq), Aap.Toque.de(e.dtDer))
        ejecutar(c, auricular, "botón ${KeyEvent.keyCodeToString(codigo).removePrefix("KEYCODE_")}")
    }

    /** Llega una pulsación por la conexión directa (mensaje 0x19). */
    fun alPulsacion(ctx: Context, p: Aap.Pulsacion) {
        val c = ctx.applicationContext
        val e = Estado.get(c)
        if (e.pulsacionesVistas == 0L) Db.get(c).anotar("Doble toque: los AirPods mandan las pulsaciones por la conexión directa (se distingue izq./der.)")
        e.pulsacionesVistas = System.currentTimeMillis()
        if (!p.doble) return
        h.post { ejecutar(c, p.auricular, "pulsación AAP") }
    }

    private fun ejecutar(c: Context, auricular: Int, via: String) {
        val ahora = SystemClock.elapsedRealtime()
        if (ahora - ultimaPulsacion < 1_500) return
        ultimaPulsacion = ahora
        val e = Estado.get(c)
        val accion = QueAuricular.accion(auricular, e.accionDistinta, e.accionIzq, e.accionDer)
        val quien = when (auricular) { 1 -> "izquierdo"; 2 -> "derecho"; else -> "no se sabe cuál" }
        ultimo = "Doble toque ($quien, $via) → ${Lanzador.texto(c, accion)}"
        Db.get(c).anotar(ultimo)
        Lanzador.lanzar(c, accion)
        Cambios.avisar()
    }

    /** «Seguir con la música»: se suelta la sesión para que «reproducir» vaya a la última app de música. */
    fun seguirMusica(ctx: Context) {
        val s = sesion; val a = am ?: ctx.getSystemService(AudioManager::class.java)
        s?.isActive = false; dueno = false
        a.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY))
        a.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY))
        h.postDelayed({ sesion?.isActive = true; revisar() }, 3_000)
    }
}

/** Lógica pura del doble toque sin música: qué auricular fue y qué acción toca. */
object QueAuricular {
    /**
     * Por la tecla que llega se sabe el auricular solo si cada uno tiene una acción distinta.
     * Devuelve 1 izquierdo, 2 derecho, 0 no se sabe.
     */
    fun porTecla(toque: Aap.Toque, izq: Aap.Toque?, der: Aap.Toque?): Int = when {
        izq == toque && der != toque -> 1
        der == toque && izq != toque -> 2
        else -> 0
    }

    /** Acción a hacer: la misma para los dos, o la de cada uno si [distinta] (sin saber cuál, la del izquierdo). */
    fun accion(auricular: Int, distinta: Boolean, izq: String, der: String): String =
        if (distinta && auricular == 2) der else izq
}
