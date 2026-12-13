package es.kalvo.airpods

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * v1.2: «Probar micrófono». Graba unos segundos por el auricular (Bluetooth de llamada, SCO, como en una llamada),
 * lo deja escuchar y dice qué auricular lleva el micrófono (dato AAP 0x08). La grabación solo vive en memoria: no se guarda.
 * Bloqueante: llamar desde un hilo de fondo.
 */
object Microfono {
    const val FRECUENCIA = 16_000

    class Resultado(
        val ok: Boolean,
        val muestras: ShortArray = ShortArray(0),
        /** Nombre del aparato por el que se grabó (p. ej. el de los AirPods) o el motivo del fallo. */
        val por: String = "",
        /** 0..1: nivel de pico. */
        val pico: Float = 0f,
        val rms: Float = 0f,
    ) {
        /** En llano: si se oye algo. */
        val nivel get() = when {
            !ok -> por
            pico < 0.01f -> "No ha entrado sonido (silencio)"
            pico < 0.08f -> "Entra muy poco sonido"
            else -> "Entra sonido bien"
        }
    }

    fun tienePermiso(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** Graba [segundos] por el micrófono Bluetooth. [progreso] recibe 0..1. */
    @SuppressLint("MissingPermission", "NewApi")
    fun grabar(ctx: Context, segundos: Int, progreso: (Float) -> Unit): Resultado {
        if (!tienePermiso(ctx)) return Resultado(false, por = "Falta el permiso de micrófono")
        if (android.os.Build.VERSION.SDK_INT < 31) return Resultado(false, por = "Hace falta Android 12 o más nuevo")
        val am = ctx.getSystemService(AudioManager::class.java)
        val sco = am.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
            ?: return Resultado(false, por = "Los AirPods no están conectados como manos libres")
        val modoAntes = am.mode
        var rec: AudioRecord? = null
        try {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (!am.setCommunicationDevice(sco)) return Resultado(false, por = "Android no dejó usar el micrófono de los AirPods")
            // El enlace de llamada tarda un poco en abrirse.
            var espera = 0
            while (am.communicationDevice?.type != AudioDeviceInfo.TYPE_BLUETOOTH_SCO && espera < 30) { Thread.sleep(100); espera++ }
            Thread.sleep(400)
            val min = AudioRecord.getMinBufferSize(FRECUENCIA, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val r = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, FRECUENCIA, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(min, FRECUENCIA))
            rec = r
            am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }?.let { r.preferredDevice = it }
            val total = FRECUENCIA * segundos
            val datos = ShortArray(total)
            r.startRecording()
            var leidas = 0
            while (leidas < total) {
                val n = r.read(datos, leidas, minOf(1600, total - leidas))
                if (n <= 0) break
                leidas += n
                progreso(leidas.toFloat() / total)
            }
            val por = r.routedDevice?.let { if (it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) it.productName.toString() else "el micrófono del móvil (no el de los AirPods)" }
                ?: sco.productName.toString()
            r.stop()
            val m = datos.copyOf(leidas)
            return Resultado(true, m, por, picoDe(m), rmsDe(m))
        } catch (e: Exception) {
            return Resultado(false, por = "No se pudo grabar (${e.javaClass.simpleName})")
        } finally {
            runCatching { rec?.release() }
            runCatching { am.clearCommunicationDevice() }
            am.mode = modoAntes
        }
    }

    /** Lo grabado, por donde suene la música (los AirPods si están puestos). */
    fun escuchar(m: ShortArray) {
        if (m.isEmpty()) return
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(FRECUENCIA).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(m.size * 2).build()
        t.write(m, 0, m.size)
        t.play()
        Thread.sleep(m.size * 1000L / FRECUENCIA + 300)
        t.stop(); t.release()
    }

    fun picoDe(m: ShortArray): Float = if (m.isEmpty()) 0f else m.maxOf { abs(it.toInt()) } / 32768f
    fun rmsDe(m: ShortArray): Float = if (m.isEmpty()) 0f else sqrt(m.sumOf { it.toDouble() * it } / m.size).toFloat() / 32768f

    /** «Micrófono en el derecho · puestos: izquierdo y derecho» con lo último que dijeron los AirPods. */
    fun quien(p: Pods?): String {
        if (p == null) return "Aún no sé nada de los AirPods"
        val puestos = listOfNotNull("izquierdo".takeIf { p.izqEnOreja }, "derecho".takeIf { p.derEnOreja })
        val mic = when (p.mic) { 1 -> "el izquierdo"; 2 -> "el derecho"; else -> "no se sabe cuál" }
        val enOreja = when (puestos.size) { 0 -> "ninguno puesto"; 1 -> "puesto el ${puestos[0]}"; else -> "puestos los dos" }
        return "Micrófono: $mic · $enOreja"
    }
}
