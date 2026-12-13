package es.kalvo.airpods

import android.util.Log

/**
 * v1.3: registro del sistema (logcat) con la etiqueta «MisAirPods», para diagnosticar por ADB:
 * `adb logcat -s MisAirPods`. Nunca números de teléfono ni nombres (ni de contactos ni de los AirPods).
 * Todo lo que va al registro de la app ([Db.anotar]) sale también aquí.
 */
object Rastro {
    const val TAG = "MisAirPods"

    fun i(texto: String) { runCatching { Log.i(TAG, texto) } }
    fun w(texto: String, e: Throwable? = null) { runCatching { if (e != null) Log.w(TAG, texto, e) else Log.w(TAG, texto) } }

    /** Error con toda la cadena de causas, en una línea: «IOException: read failed… ← causa: …». */
    fun cadena(e: Throwable): String = generateSequence(e) { it.cause?.takeIf { c -> c !== it } }.take(5)
        .joinToString(" ← causa: ") { "${it.javaClass.simpleName}: ${it.message ?: ""}".trim() }
}
