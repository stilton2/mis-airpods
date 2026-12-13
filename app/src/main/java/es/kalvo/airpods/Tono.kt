package es.kalvo.airpods

/**
 * v1.3: silenciar el tono de llamada mientras la voz dice quién llama, y devolverlo SIEMPRE como estaba.
 * Puro (sin Android) para probarlo: el audio y la memoria van por interfaces. En la app: [Llamadas] con `AudioManager`
 * (`adjustStreamVolume(STREAM_RING, ADJUST_MUTE/UNMUTE)`, sin permisos especiales ni «No molestar») y [Estado] como memoria,
 * que se guarda en disco ANTES de tocar nada: si la app se cierra a mitad, al volver a arrancar se devuelve.
 */
object TonoLlamada {
    /** `AudioManager.RINGER_MODE_NORMAL`. */
    const val MODO_NORMAL = 2

    interface Audio {
        fun modo(): Int
        fun volumen(): Int
        fun silenciado(): Boolean
        fun silenciar()
        fun quitarSilencio()
        fun ponerModo(m: Int)
        fun ponerVolumen(v: Int)
    }

    interface Memoria {
        var silenciado: Boolean
        var modoAntes: Int
        var volAntes: Int
    }

    /**
     * Silencia el tono si ahora suena (modo normal y volumen > 0). Devuelve si quedó silenciado por nosotros.
     * Si ya estaba en vibración, silencio o volumen 0, no toca nada.
     */
    fun silenciar(a: Audio, m: Memoria): Boolean {
        if (m.silenciado) return true
        val modo = runCatching { a.modo() }.getOrElse { return false }
        val vol = runCatching { a.volumen() }.getOrElse { return false }
        if (modo != MODO_NORMAL || vol <= 0 || runCatching { a.silenciado() }.getOrDefault(true)) return false
        // Primero se apunta cómo estaba, luego se toca.
        m.modoAntes = modo; m.volAntes = vol; m.silenciado = true
        if (runCatching { a.silenciar() }.isFailure) { restaurar(a, m); return false }
        return true
    }

    /**
     * Devuelve el tono como estaba. Se puede llamar muchas veces (solo actúa si lo silenciamos nosotros).
     * Devuelve si tuvo que hacer algo.
     */
    fun restaurar(a: Audio, m: Memoria): Boolean {
        if (!m.silenciado) return false
        val modoAntes = m.modoAntes; val volAntes = m.volAntes
        runCatching { a.quitarSilencio() }
        if (modoAntes >= 0 && runCatching { a.modo() }.getOrNull() != modoAntes) runCatching { a.ponerModo(modoAntes) }
        if (volAntes > 0 && runCatching { a.volumen() }.getOrNull() != volAntes) runCatching { a.ponerVolumen(volAntes) }
        m.silenciado = false; m.modoAntes = -1; m.volAntes = -1
        return true
    }
}
