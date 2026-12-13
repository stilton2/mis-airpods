package es.kalvo.airpods

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.content.res.Configuration

/** Notificaciones y la ventanita de bateria al abrir la tapa. */
object Avisos {
    const val CANAL_BATERIA = "bateria"
    const val CANAL_CAJA = "caja"
    const val CANAL_VENTANA = "ventana"
    const val CANAL_USO = "uso"

    private fun canales(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CANAL_BATERIA, "Batería baja", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CANAL_CAJA, "Caja olvidada", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CANAL_VENTANA, "Batería al abrir la caja", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CANAL_USO, "Muchas horas seguidas", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun abrirApp(ctx: Context, destino: String? = null): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (destino != null) i.putExtra("destino", destino)
        return PendingIntent.getActivity(ctx, destino.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** Sin permiso de notificaciones el sistema simplemente no la enseña. */
    fun notificar(ctx: Context, canal: String, id: Int, titulo: String, texto: String, abrirMapa: Boolean = false, caduca: Long = 0) {
        canales(ctx)
        val b = Notification.Builder(ctx, canal).setSmallIcon(R.drawable.ic_notif).setContentTitle(titulo).setContentText(texto)
            .setStyle(Notification.BigTextStyle().bigText(texto)).setAutoCancel(true)
            .setContentIntent(abrirApp(ctx, if (abrirMapa) "mapa" else null))
        if (caduca > 0) b.setTimeoutAfter(caduca)
        ctx.getSystemService(NotificationManager::class.java).notify(id, b.build())
    }

    /** v1.2: notificación con su propio PendingIntent (abrir el asistente si Android no dejó abrirlo solo). */
    fun notificarCon(ctx: Context, canal: String, id: Int, titulo: String, texto: String, pi: PendingIntent, caduca: Long = 0) {
        canales(ctx)
        val b = Notification.Builder(ctx, canal).setSmallIcon(R.drawable.ic_notif).setContentTitle(titulo).setContentText(texto)
            .setAutoCancel(true).setContentIntent(pi)
        if (caduca > 0) b.setTimeoutAfter(caduca)
        ctx.getSystemService(NotificationManager::class.java).notify(id, b.build())
    }

    fun textoBaterias(p: Pods): String {
        fun b(n: Int) = if (n < 0) "?" else "$n %"
        if (p.unico) return "Batería ${b(p.izq)}" + if (p.izqCarga) " · cargando" else ""
        return "Caja ${b(p.caja)}  ·  Izq. ${b(p.izq)}  ·  Der. ${b(p.der)}"
    }

    private var ventana: View? = null

    /** Ventanita encima de todo (si hay permiso); si no, una notificacion emergente. */
    fun ventanita(ctx: Context, p: Pods) {
        val app = ctx.applicationContext
        if (!Settings.canDrawOverlays(app)) {
            notificar(app, CANAL_VENTANA, 30, "AirPods", textoBaterias(p), caduca = 8000)
            return
        }
        Handler(Looper.getMainLooper()).post {
            val wm = app.getSystemService(WindowManager::class.java)
            ventana?.let { runCatching { wm.removeView(it) } }
            val oscuro = (app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val fondo = if (oscuro) 0xFF2A2D33.toInt() else 0xFFF4F6FA.toInt()
            val texto = if (oscuro) 0xFFEDEDED.toInt() else 0xFF1B1B1F.toInt()
            val dp = app.resources.displayMetrics.density
            fun tv(s: String, sp: Float, bold: Boolean = false) = TextView(app).apply {
                text = s; textSize = sp; setTextColor(texto); gravity = Gravity.CENTER
                if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            }
            fun col(titulo: String, valor: Int, carga: Boolean) = LinearLayout(app).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                addView(tv(if (valor < 0) "?" else "$valor %", 26f, true))
                addView(tv(titulo + if (carga) " · carga" else "", 13f))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val fila = LinearLayout(app).apply {
                orientation = LinearLayout.HORIZONTAL
                if (p.unico) addView(col("Batería", p.izq, p.izqCarga))
                else { addView(col("Izq.", p.izq, p.izqCarga)); addView(col("Caja", p.caja, p.cajaCarga)); addView(col("Der.", p.der, p.derCarga)) }
            }
            val tarjeta = LinearLayout(app).apply {
                orientation = LinearLayout.VERTICAL
                val pad = (20 * dp).toInt(); setPadding(pad, pad, pad, pad)
                background = GradientDrawable().apply { setColor(fondo); cornerRadius = 28 * dp }
                addView(tv(Apple.nombreModelo(p.modelo), 14f))
                addView(fila)
                elevation = 12 * dp
                setOnClickListener { runCatching { wm.removeView(this) }; ventana = null }
            }
            val lp = WindowManager.LayoutParams(
                (320 * dp).toInt(), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT,
            ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = (96 * dp).toInt() }
            runCatching { wm.addView(tarjeta, lp); ventana = tarjeta }
            Handler(Looper.getMainLooper()).postDelayed({
                if (ventana === tarjeta) { runCatching { wm.removeView(tarjeta) }; ventana = null }
            }, 6000)
        }
    }
}
