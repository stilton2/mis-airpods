package es.kalvo.airpods

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telephony.TelephonyManager
import java.util.Locale

/**
 * v1.2: dice quién llama por el auricular puesto (síntesis de voz del sistema, en español).
 * Solo mientras corre el servicio [Vigia] (AirPods conectados) y solo si llevas algún auricular en la oreja.
 * Escucha el aviso del sistema «el teléfono suena» (`PHONE_STATE`); el número viene en ese aviso solo con el permiso de
 * registro de llamadas. Nombre por la agenda (`PhoneLookup`). No guarda nada: ni números ni nombres (tampoco en el registro).
 * Con 2 SIM da igual por cuál entra: el aviso es el mismo.
 */
object Llamadas {
    val PERMISOS = listOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS)
    /** Canales de audio para la voz: el que mejor llegue al auricular mientras suena el tono. */
    val CANALES = listOf("Música", "Tono de llamada", "Llamada")

    private val h = Handler(Looper.getMainLooper())
    private var receptor: BroadcastReceiver? = null
    private var tts: TextToSpeech? = null
    @Volatile private var ttsListo = false
    private var numero: String? = null
    private var programado = false
    private var pendiente: String? = null
    private var foco: AudioFocusRequest? = null

    fun tienePermisos(ctx: Context) = PERMISOS.all { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Desde [Vigia] (hilo principal). */
    fun iniciar(ctx: Context) {
        val c = ctx.applicationContext
        val e = Estado.get(c)
        if (!e.quienLlama || !tienePermisos(c)) { parar(c); return }
        restaurarTonoSiHaceFalta(c)
        if (receptor != null) return
        prepararVoz(c)
        receptor = object : BroadcastReceiver() {
            override fun onReceive(x: Context, i: Intent) = alCambiar(c, i)
        }
        val filtro = IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
        if (android.os.Build.VERSION.SDK_INT >= 33) c.registerReceiver(receptor, filtro, Context.RECEIVER_EXPORTED) else c.registerReceiver(receptor, filtro)
        Db.get(c).anotar("Decir quién llama: en marcha")
    }

    fun parar(ctx: Context) {
        receptor?.let { runCatching { ctx.applicationContext.unregisterReceiver(it) } }
        receptor = null
        h.removeCallbacksAndMessages(null); programado = false; numero = null; sonando = false
        acabar(ctx.applicationContext)
        tts?.let { runCatching { it.stop(); it.shutdown() } }
        tts = null; ttsListo = false
    }

    private fun prepararVoz(c: Context) {
        if (tts != null) return
        tts = TextToSpeech(c) { st ->
            ttsListo = st == TextToSpeech.SUCCESS
            if (ttsListo) {
                tts?.language = Locale.forLanguageTag("es-ES")
                pendiente?.let { pendiente = null; hablar(c, it) }
            } else Db.get(c).anotar("Decir quién llama: la voz del sistema no arranca")
        }
    }

    @Suppress("DEPRECATION")
    private fun alCambiar(c: Context, i: Intent) {
        when (i.getStringExtra(TelephonyManager.EXTRA_STATE)) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                // Android manda el aviso dos veces: sin número y (con permiso) con número. Se espera un poco por el segundo.
                i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)?.let { numero = it }
                if (!programado) { programado = true; sonando = true; Rastro.i("Llamada: suena"); h.postDelayed({ decir(c) }, 1_500) }
            }
            else -> { // descolgada o colgada: se calla y el tono vuelve como estaba
                Rastro.i("Llamada: " + if (i.getStringExtra(TelephonyManager.EXTRA_STATE) == TelephonyManager.EXTRA_STATE_OFFHOOK) "descolgada" else "colgada")
                h.removeCallbacksAndMessages(null); programado = false; numero = null; sonando = false
                tts?.stop(); acabar(c)
            }
        }
    }

    // ---------- v1.3: silenciar el tono mientras habla ----------
    @Volatile private var sonando = false
    /** Cuántas veces se ha dicho el nombre en esta llamada (se dice 2 si da tiempo). */
    private var veces = 0
    private var textoLlamada: String? = null
    /** Tope: pase lo que pase, a los 25 s el tono vuelve. */
    private const val TOPE = 25_000L
    private val tope = Runnable { app?.let { Rastro.w("Llamada: tope de tiempo, devuelvo el tono"); acabar(it) } }
    private var app: Context? = null

    private class AudioReal(c: Context) : TonoLlamada.Audio {
        private val am = c.getSystemService(AudioManager::class.java)
        override fun modo() = am.ringerMode
        override fun volumen() = am.getStreamVolume(AudioManager.STREAM_RING)
        override fun silenciado() = am.isStreamMute(AudioManager.STREAM_RING)
        override fun silenciar() = am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_MUTE, 0)
        override fun quitarSilencio() = am.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_UNMUTE, 0)
        override fun ponerModo(m: Int) { am.ringerMode = m }
        override fun ponerVolumen(v: Int) = am.setStreamVolume(AudioManager.STREAM_RING, v, 0)
    }

    private class MemoriaReal(c: Context) : TonoLlamada.Memoria {
        private val e = Estado.get(c)
        override var silenciado: Boolean get() = e.tonoSilenciado; set(v) { e.tonoSilenciado = v }
        override var modoAntes: Int get() = e.tonoModoAntes; set(v) { e.tonoModoAntes = v }
        override var volAntes: Int get() = e.tonoVolAntes; set(v) { e.tonoVolAntes = v }
    }

    /** Fin de la voz de la llamada (acabó, descolgaste, colgaste, falló o tope): fuera foco y el tono como estaba. */
    private fun acabar(c: Context) {
        h.removeCallbacks(tope)
        soltarFoco(c)
        val hecho = runCatching { TonoLlamada.restaurar(AudioReal(c), MemoriaReal(c)) }.getOrElse { Rastro.w("Llamada: no pude devolver el tono", it); false }
        if (hecho) Rastro.i("Llamada: tono devuelto como estaba")
        veces = 0; textoLlamada = null
    }

    /** Si la app se cerró con el tono silenciado (o algo falló), se devuelve. Al arrancar y al abrir la app. */
    fun restaurarTonoSiHaceFalta(ctx: Context) {
        val c = ctx.applicationContext
        if (sonando || !Estado.get(c).tonoSilenciado) return
        if (runCatching { TonoLlamada.restaurar(AudioReal(c), MemoriaReal(c)) }.getOrDefault(false)) {
            Db.get(c).anotar("Llamada: el tono se había quedado silenciado; devuelto como estaba")
        }
    }

    private fun puesto(c: Context): Boolean {
        val e = Estado.get(c)
        val u = e.ultimo ?: return false
        return e.conectado && (u.izqEnOreja || u.derEnOreja)
    }

    private fun decir(c: Context) {
        if (!sonando) return
        if (!puesto(c)) { Db.get(c).anotar("Llamada: sin auricular puesto, no digo nada"); return }
        val n = numero
        Thread {
            val nombre = n?.let { buscarNombre(c, it) }
            val texto = QuienLlama.texto(nombre, n)
            Db.get(c).anotar("Llamada: digo quién llama" + if (nombre != null) " (está en la agenda)" else if (n.isNullOrBlank()) " (sin número)" else " (no está en la agenda)")
            h.post { if (sonando) { veces = 0; textoLlamada = texto; hablar(c, texto, llamada = true) } }
        }.start()
    }

    private fun buscarNombre(c: Context, numero: String): String? {
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(numero))
        return runCatching {
            c.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { cur ->
                if (cur.moveToFirst()) cur.getString(0) else null
            }
        }.getOrNull()
    }

    private fun atributos(canal: Int): AudioAttributes = AudioAttributes.Builder().apply {
        when (canal) {
            1 -> setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            2 -> setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            else -> setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        }
    }.build()

    /**
     * Dice [texto] (también para «Probar la voz» en la app). Baja el resto un momento y lo devuelve al acabar.
     * v1.3, [llamada]: además silencia el tono de llamada mientras habla (si no, tapa el nombre), lo repite una vez si sigue
     * sonando y luego devuelve el tono como estaba. También al descolgar, colgar, fallar la voz o a los 25 s.
     */
    fun hablar(ctx: Context, texto: String, llamada: Boolean = false) {
        val c = ctx.applicationContext
        app = c
        prepararVoz(c)
        val t = tts ?: return
        if (!ttsListo) { pendiente = texto; return }
        val at = atributos(Estado.get(c).canalVoz)
        t.setAudioAttributes(at)
        val am = c.getSystemService(AudioManager::class.java)
        if (foco == null) foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(at).build().also { am.requestAudioFocus(it) }
        if (llamada) {
            val ok = runCatching { TonoLlamada.silenciar(AudioReal(c), MemoriaReal(c)) }.getOrElse { Rastro.w("Llamada: no pude silenciar el tono", it); false }
            Rastro.i("Llamada: " + if (ok) "tono silenciado mientras hablo" else "tono sin tocar (ya en silencio/vibración o no se pudo)")
            h.removeCallbacks(tope); h.postDelayed(tope, TOPE)
        }
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { h.post { alAcabarFrase(c, id) } }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { h.post { Rastro.w("Voz: error al hablar"); if (id == "llamada") acabar(c) else soltarFoco(c) } }
            override fun onError(id: String?, code: Int) { h.post { Rastro.w("Voz: error $code al hablar"); if (id == "llamada") acabar(c) else soltarFoco(c) } }
        })
        t.speak(texto, TextToSpeech.QUEUE_FLUSH, null, if (llamada) "llamada" else "prueba")
    }

    private fun alAcabarFrase(c: Context, id: String?) {
        if (id != "llamada") { soltarFoco(c); return }
        veces++
        val texto = textoLlamada
        if (sonando && veces < 2 && texto != null) {
            // Una segunda vez si sigue sonando (tras una pausa corta).
            h.postDelayed({ if (sonando) tts?.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "llamada") else acabar(c) }, 700)
        } else acabar(c)
    }

    private fun soltarFoco(c: Context) {
        foco?.let { runCatching { c.getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) } }
        foco = null
    }

    /** Para «Probar la voz» con la app abierta (sin servicio no hay voz preparada: se prepara aquí y se apaga sola). */
    fun probar(ctx: Context) {
        hablar(ctx, QuienLlama.texto("Contacto de prueba", null))
        if (receptor == null) h.postDelayed({ if (receptor == null) { tts?.shutdown(); tts = null; ttsListo = false } }, 8_000)
    }
}
