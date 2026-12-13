package es.kalvo.airpods

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.Manifest
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.TimeUnit

data class Pos(val lat: Double, val lon: Double, val precision: Float)

/** Ubicacion puntual, una sola vez (bloqueante: se llama desde un hilo de fondo, nunca desde el hilo principal). */
object Ubicacion {
    @SuppressLint("MissingPermission")
    fun ahora(ctx: Context): Pos? {
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        val cliente = LocationServices.getFusedLocationProviderClient(ctx.applicationContext)
        // v1.3: precisión «equilibrada» (wifi y antenas; el GPS solo si el sistema lo ve necesario). Antes era alta precisión.
        Rastro.i("Ubicación: pido una (equilibrada)")
        val r = runCatching {
            val req = CurrentLocationRequest.Builder().setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY)
                .setDurationMillis(7000).setMaxUpdateAgeMillis(30_000).build()
            Tasks.await(cliente.getCurrentLocation(req, null), 9, TimeUnit.SECONDS)
        }.getOrNull()?.let { Pos(it.latitude, it.longitude, it.accuracy) }
            ?: runCatching { Tasks.await(cliente.lastLocation, 2, TimeUnit.SECONDS) }.getOrNull()
                ?.let { Pos(it.latitude, it.longitude, it.accuracy) }
        Rastro.i("Ubicación: " + (r?.let { "±${it.precision.toInt()} m" } ?: "ninguna"))
        return r
    }
}
