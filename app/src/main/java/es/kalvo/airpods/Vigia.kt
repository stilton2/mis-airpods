package es.kalvo.airpods

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * Servicio en primer plano mientras los AirPods están conectados al móvil (como el MonitorService de CAPod, tipo
 * «connectedDevice»). Mantiene viva la conexión AAP y un escaneo BLE rápido con el filtro de CAPod. Lleva una
 * notificación fija con la batería. Se para solo al desconectarse los AirPods.
 * Motivo (dumpsys del S24, 2026-12-10): Samsung «congela» el escaneo de una app sin servicio en primer plano.
 */
class Vigia : Service() {
    companion object {
        const val CANAL = "vigia"
        private const val ID = 1
        private const val PARAR = "es.kalvo.airpods.PARAR"
        @Volatile var activo = false; private set

        /** Arranca (o refresca) la vigilancia. [dev]: los AirPods recién conectados, si se saben. */
        fun arrancar(ctx: Context, dev: BluetoothDevice? = null) {
            val i = Intent(ctx, Vigia::class.java)
            if (dev != null) i.putExtra(BluetoothDevice.EXTRA_DEVICE, dev)
            runCatching { ctx.startForegroundService(i) }.onFailure {
                // Android 12+ no deja arrancar desde segundo plano en algunos casos: se apunta para el diagnóstico.
                Db.get(ctx).anotar("No pude arrancar la vigilancia: ${it.javaClass.simpleName}")
                // v1.3: de reserva, el escaneo de fondo (se quita al desconectar).
                Escaneo.iniciar(ctx)
            }
        }

        fun parar(ctx: Context) {
            if (activo) runCatching { ctx.startService(Intent(ctx, Vigia::class.java).setAction(PARAR)) }
        }

        /** v1.4: canal de la notificación cuando «Notificación con la batería» está apagada. */
        const val CANAL_OCULTO = "vigia_oculta"

        /**
         * La notificación del servicio. Android obliga a que un servicio en primer plano lleve una (no se puede quitar).
         * v1.4, ajuste «Notificación con la batería» ([Estado.notifBateria]):
         *  - encendido (como hasta ahora): canal «AirPods conectados», con la batería, se repinta con cada dato.
         *  - apagado: canal aparte «Servicio en marcha» de importancia mínima (sin icono arriba ni sonido), texto fijo
         *    sin batería, no se repinta y se puede deslizar para quitarla (Android 14+). Quien quiera que no salga ni
         *    abajo puede apagar ese canal en los ajustes del sistema (botón en Detalles): el servicio sigue igual.
         */
        fun aviso(ctx: Context, p: Pods?): Notification {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (!Estado.get(ctx).notifBateria) {
                nm.createNotificationChannel(NotificationChannel(CANAL_OCULTO, "Servicio en marcha", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Android exige este aviso mientras la app vigila los AirPods. Puedes apagarlo: la app sigue igual."
                    setShowBadge(false)
                })
                return Notification.Builder(ctx, CANAL_OCULTO).setSmallIcon(R.drawable.ic_notif)
                    .setContentTitle("Mis AirPods está atento").setOngoing(false).setShowWhen(false)
                    .setContentIntent(Avisos.abrirApp(ctx)).build()
            }
            nm.createNotificationChannel(NotificationChannel(CANAL, "AirPods conectados", NotificationManager.IMPORTANCE_MIN))
            val texto = p?.let { Avisos.textoBaterias(it) } ?: "Leyendo la batería…"
            return Notification.Builder(ctx, CANAL).setSmallIcon(R.drawable.ic_notif)
                .setContentTitle("AirPods conectados").setContentText(texto).setOngoing(true)
                .setStyle(Notification.DecoratedCustomViewStyle())   // v1.4.1: ruedas como el widget y la app
                .setCustomContentView(Widget.notificacion(ctx, p)).setCustomBigContentView(Widget.notificacion(ctx, p))
                .setContentIntent(Avisos.abrirApp(ctx)).build()
        }

        /** v1.4: tras cambiar «Notificación con la batería»: se cambia ya la del servicio si está en marcha. */
        fun cambiarNotificacion(ctx: Context) {
            if (!activo) return
            runCatching { ctx.getSystemService(NotificationManager::class.java).notify(ID, aviso(ctx, Estado.get(ctx).ultimo)) }
        }

        /** v1.2: tras cambiar un ajuste en la app (asistente, quién llama, caja olvidada): se aplica si el servicio corre. */
        fun refrescar(ctx: Context) {
            if (!activo) return
            val c = ctx.applicationContext
            Handler(Looper.getMainLooper()).post { Botones.iniciar(c); Llamadas.iniciar(c); Thread { Seguimiento.revisar(c) }.start() }
        }

        /** Repinta la notificación fija con la última batería. */
        fun actualizar(ctx: Context, p: Pods) {
            if (!activo || !Estado.get(ctx).notifBateria) return
            runCatching { ctx.getSystemService(NotificationManager::class.java).notify(ID, aviso(ctx, p)) }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val minuto = object : Runnable {
        override fun run() {
            val c = applicationContext
            Thread { runCatching { Motor.cadaMinuto(c) } }.start()
            main.postDelayed(this, 60_000)
        }
    }
    private val comprobar = Runnable { if (!Estado.get(this).conectado) { Db.get(this).anotar("Vigilancia: AirPods no conectados, paro"); stopSelf() } }

    override fun onBind(intent: Intent?): IBinder? = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(ID, aviso(this, Estado.get(this).ultimo), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (e: Exception) {
            Db.get(this).anotar("Vigilancia sin permiso para arrancar: ${e.javaClass.simpleName}")
            Escaneo.iniciar(this) // v1.3: de reserva
            stopSelf(); return START_NOT_STICKY
        }
        if (intent?.action == PARAR) { stopSelf(); return START_NOT_STICKY }
        if (!activo) { activo = true; Db.get(this).anotar("Vigilancia en marcha (AAP + escaneo rápido + actividad)") }
        Escaneo.iniciarRapido(this)
        // v1.3: el reconocimiento de actividad (coche / andando) solo mientras los AirPods están conectados.
        Escaneo.iniciarActividad(this)
        // v1.3: con el servicio en marcha sobra el escaneo de fondo (PendingIntent): se quita si quedó de antes.
        Escaneo.parar(this)
        // v1.2: doble toque sin música, decir quién llama y el aviso por minuto (horas seguidas, caja olvidada).
        Botones.iniciar(this); Llamadas.iniciar(this)
        main.removeCallbacks(minuto); main.postDelayed(minuto, 60_000)
        val dev = intent?.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
        // v1.3: recién conectados se espera 3 s antes del primer intento AAP (que el móvil acabe de montar el audio).
        if (dev != null) AapConexion.iniciar(this, dev, espera = 3_000) else buscarConectados(this) { d ->
            if (d != null) { Estado.get(this).conectado = true; AapConexion.iniciar(this, d) }
        }
        // Si a los 30 s no hay AirPods conectados, se para (no se queda la notificación para nada).
        main.removeCallbacks(comprobar); main.postDelayed(comprobar, 30_000)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        activo = false
        main.removeCallbacks(comprobar); main.removeCallbacks(minuto)
        Botones.parar(this); Llamadas.parar(this); Seguimiento.parar(this)
        AapConexion.detener()
        Escaneo.pararRapido(this)
        // v1.3: desconectados → fuera escaneo de fondo y actividad (si no, el de reserva sigue mientras estén conectados).
        if (!Estado.get(this).conectado) Escaneo.alDejarDeVigilar(this)
        Db.get(this).anotar("Vigilancia parada")
        Cambios.avisar()
        super.onDestroy()
    }
}

/** Busca unos AirPods conectados ahora mismo (perfiles de audio y manos libres). Responde en el hilo principal. */
@SuppressLint("MissingPermission")
fun buscarConectados(ctx: Context, alAcabar: (BluetoothDevice?) -> Unit) {
    if (!Escaneo.tiene(ctx, Manifest.permission.BLUETOOTH_CONNECT)) { alAcabar(null); return }
    val ad = ctx.getSystemService(BluetoothManager::class.java)?.adapter
    if (ad == null || !ad.isEnabled) { alAcabar(null); return }
    val perfiles = listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET)
    var pendientes = perfiles.size
    var hallado: BluetoothDevice? = null
    fun fin() { if (--pendientes == 0) alAcabar(hallado) }
    perfiles.forEach { perfil ->
        val ok = runCatching {
            ad.getProfileProxy(ctx.applicationContext, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
                    runCatching { proxy.connectedDevices.firstOrNull { Escaneo.esNuestros(ctx, it) } }.getOrNull()?.let { hallado = hallado ?: it }
                    runCatching { ad.closeProfileProxy(p, proxy) }
                    fin()
                }
                override fun onServiceDisconnected(p: Int) {}
            }, perfil)
        }.getOrDefault(false)
        if (!ok) fin()
    }
}
