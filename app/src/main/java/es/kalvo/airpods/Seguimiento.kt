package es.kalvo.airpods

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Looper
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/**
 * v1.2: ubicación cada minuto (gasto «equilibrado», solo si te mueves más de 25 m) mientras llevas un auricular puesto,
 * para el aviso «te dejas la caja» ([CajaOlvidada]). Solo dentro del servicio [Vigia]; se para al quitártelos o desconectar.
 */
@SuppressLint("MissingPermission")
object Seguimiento {
    private var cb: LocationCallback? = null
    @Volatile var enMarcha = false; private set

    private fun permiso(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Arranca o para según el estado (lo llaman el motor al cambiar algo y el servicio cada minuto). */
    @Synchronized fun revisar(ctx: Context) {
        val c = ctx.applicationContext
        val e = Estado.get(c)
        val u = e.ultimo
        val quiere = Vigia.activo && e.avisoOlvido && e.conectado && u != null && (u.izqEnOreja || u.derEnOreja) && !u.todoEnCaja && permiso(c)
        if (quiere && cb == null) iniciar(c) else if (!quiere && cb != null) parar(c)
    }

    private fun iniciar(c: Context) {
        val cliente = LocationServices.getFusedLocationProviderClient(c)
        val req = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 60_000)
            .setMinUpdateIntervalMillis(30_000).setMinUpdateDistanceMeters(25f).build()
        val nuevo = object : LocationCallback() {
            override fun onLocationResult(r: LocationResult) {
                val l: Location = r.lastLocation ?: return
                // Más de 25 km/h: vas en vehículo aunque el reconocimiento de actividad aún no lo sepa.
                val rapido = l.hasSpeed() && l.speed > 7f
                Thread { Motor.posicion(c, Pos(l.latitude, l.longitude, l.accuracy), rapido) }.start()
            }
        }
        runCatching { cliente.requestLocationUpdates(req, nuevo, Looper.getMainLooper()) }.onSuccess {
            cb = nuevo; enMarcha = true
            Rastro.i("Ubicación continua: en marcha (cada minuto, equilibrada)")
            Db.get(c).anotar("Te dejas la caja: vigilo dónde estás mientras llevas un auricular")
        }
    }

    @Synchronized fun parar(ctx: Context) {
        val c = ctx.applicationContext
        cb?.let { runCatching { LocationServices.getFusedLocationProviderClient(c).removeLocationUpdates(it) } }
        if (cb != null) Db.get(c).anotar("Te dejas la caja: dejo de vigilar la ubicación")
        cb = null; enMarcha = false
    }
}
