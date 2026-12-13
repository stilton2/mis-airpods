package es.kalvo.airpods

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionResult

/** Llegan anuncios de Apple (filtrados por el sistema) aunque la app este cerrada. */
class EscaneoReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(ctx: Context, i: Intent) {
        val lista = i.getParcelableArrayListExtra<ScanResult>(BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT) ?: return
        val pods = lista.mapNotNull { r ->
            val d = r.scanRecord?.getManufacturerSpecificData(FABRICANTE_APPLE) ?: return@mapNotNull null
            Apple.decodificar(d, r.rssi, System.currentTimeMillis(), Escaneo.dir(r))
        }
        if (pods.isEmpty()) return
        Motor.enSegundoPlano(this) { Motor.anuncios(ctx.applicationContext, pods) }
    }
}

/** Conexion/desconexion de AirPods, arranque del movil y bluetooth encendido/apagado. */
class ConexionReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(ctx: Context, i: Intent) {
        val app = ctx.applicationContext
        when (i.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED, BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                val d = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                if (!Escaneo.esNuestros(app, d)) return
                val conecta = i.action == BluetoothDevice.ACTION_ACL_CONNECTED
                Estado.get(app).conectado = conecta
                Rastro.i(if (conecta) "AirPods conectados (Bluetooth)" else "AirPods desconectados (Bluetooth)")
                // v1.1: con los AirPods conectados, servicio en primer plano con la conexión AAP (como CAPod).
                // Android deja arrancarlo desde aquí: es un aviso de Bluetooth que pide BLUETOOTH_CONNECT.
                // v1.3: escaneo y actividad solo mientras están conectados: los arranca el servicio y se paran con él.
                if (conecta) Vigia.arrancar(app, d)
                else if (Vigia.activo) Vigia.parar(app) else Escaneo.alDejarDeVigilar(app)
                Motor.enSegundoPlano(this) { Motor.conexion(app, conecta) }
            }
            BluetoothAdapter.ACTION_STATE_CHANGED -> {
                if (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, 0) == BluetoothAdapter.STATE_ON) Escaneo.arrancarTodo(app)
            }
            else -> Escaneo.arrancarTodo(app) // BOOT_COMPLETED, MY_PACKAGE_REPLACED
        }
    }
}

class ActividadReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (!ActivityTransitionResult.hasResult(i)) return
        val r = ActivityTransitionResult.extractResult(i) ?: return
        val app = ctx.applicationContext
        Motor.enSegundoPlano(this) {
            r.transitionEvents.forEach { Motor.actividad(app, it.activityType, it.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER) }
            // v1.3: con los AirPods desconectados solo sigue mientras la caja va en el vehículo (y como mucho 2 h).
            if (!Vigia.activo) Escaneo.revisarActividad(app)
        }
    }
}
