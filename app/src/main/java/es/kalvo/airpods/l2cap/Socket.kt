// Adaptado de CAPod (github.com/d4rken-org/capod, GPL-3.0): common/bluetooth/l2cap/L2capSocketFactory.kt
package es.kalvo.airpods.l2cap

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import java.io.IOException

/**
 * Socket L2CAP de Bluetooth clásico (BR/EDR), sin cifrado extra, al PSM que se pida.
 * 1) API pública BluetoothSocketSettings (Android 17+, por reflexión). 2) Método oculto `createInsecureL2capSocket`
 * con [HiddenApiBypass] (lo mismo que hace CAPod). El socket sale sin conectar.
 * [via] dice por dónde se creó, para el diagnóstico.
 */
@SuppressLint("MissingPermission")
object Socket {
    private const val TYPE_L2CAP = 3

    fun crear(device: BluetoothDevice, psm: Int, via: (String) -> Unit = {}): BluetoothSocket {
        require(psm > 0)
        publica(device, psm)?.let { via("API pública"); return it }
        via("método oculto")
        return oculta(device, psm)
    }

    private fun publica(device: BluetoothDevice, psm: Int): BluetoothSocket? = try {
        val settingsClass = Class.forName("android.bluetooth.BluetoothSocketSettings")
        val builderClass = Class.forName("android.bluetooth.BluetoothSocketSettings\$Builder")
        val b = builderClass.getDeclaredConstructor().newInstance()
        builderClass.getMethod("setSocketType", Int::class.javaPrimitiveType).invoke(b, TYPE_L2CAP)
        builderClass.getMethod("setL2capPsm", Int::class.javaPrimitiveType).invoke(b, psm)
        builderClass.getMethod("setAuthenticationRequired", Boolean::class.javaPrimitiveType).invoke(b, false)
        builderClass.getMethod("setEncryptionRequired", Boolean::class.javaPrimitiveType).invoke(b, false)
        val settings = builderClass.getMethod("build").invoke(b)
        BluetoothDevice::class.java.getMethod("createUsingSocketSettings", settingsClass).invoke(device, settings) as BluetoothSocket
    } catch (e: Exception) {
        val causa = if (e is java.lang.reflect.InvocationTargetException) e.cause ?: e else e
        if (causa is SecurityException) throw causa
        null
    }

    private fun oculta(device: BluetoothDevice, psm: Int): BluetoothSocket {
        HiddenApiBypass.setExemptions("Landroid/bluetooth/")
        return try {
            BluetoothDevice::class.java.getDeclaredMethod("createInsecureL2capSocket", Int::class.javaPrimitiveType)
                .invoke(device, psm) as BluetoothSocket
        } catch (e: java.lang.reflect.InvocationTargetException) {
            throw e.cause ?: IOException("createInsecureL2capSocket falló", e)
        } catch (e: NoSuchMethodException) {
            throw e
        } catch (e: SecurityException) {
            throw e
        } catch (e: ReflectiveOperationException) {
            throw IOException("No se pudo crear el socket L2CAP", e)
        }
    }
}
