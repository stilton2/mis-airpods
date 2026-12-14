package es.kalvo.airpods

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v1.4: widget «Baterías», como el del iPhone: tarjeta redondeada con un aro por auricular y otro para la caja, su dibujo
 * dentro y el % debajo; claro/oscuro solos (colores en res/values/colors.xml y values-night). Dos entradas en la lista de widgets:
 * 4x2 ([AirPodsWidget], la misma clase que el widget de la v1.0–v1.3: los que ya estaban puestos pasan solos al aspecto
 * nuevo) y 2x2 ([AirPodsWidgetPequeno]). Los dos se adaptan al tamaño: 4x1 (fila), 2x2 y 4x2.
 * Se repinta cuando cambia el dato ([Motor]), al cambiar el modelo y al cambiar el tamaño.
 */
class AirPodsWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) { Widget.pintar(ctx, m, ids) }
    override fun onAppWidgetOptionsChanged(ctx: Context, m: AppWidgetManager, id: Int, o: Bundle) { Widget.pintar(ctx, m, intArrayOf(id)) }
}

class AirPodsWidgetPequeno : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) { Widget.pintar(ctx, m, ids) }
    override fun onAppWidgetOptionsChanged(ctx: Context, m: AppWidgetManager, id: Int, o: Bundle) { Widget.pintar(ctx, m, intArrayOf(id)) }
}

object Widget {
    fun actualizar(ctx: Context) {
        val m = AppWidgetManager.getInstance(ctx) ?: return
        val ids = m.getAppWidgetIds(ComponentName(ctx, AirPodsWidget::class.java)) +
            m.getAppWidgetIds(ComponentName(ctx, AirPodsWidgetPequeno::class.java))
        if (ids.isNotEmpty()) pintar(ctx, m, ids)
    }

    /** Qué aspecto toca según el tamaño (dp): fila baja (4x1), pequeño (2x2) o ancho (4x2). Puro, con prueba. */
    enum class Forma { FILA, PEQUENO, ANCHO }
    fun forma(anchoDp: Int, altoDp: Int): Forma = when {
        altoDp in 1 until 100 -> Forma.FILA
        anchoDp in 1 until 220 -> Forma.PEQUENO
        else -> Forma.ANCHO
    }

    /** Nivel del aro (0..10000) para un %; -1 (sin dato) = vacío. */
    fun nivel(pc: Int): Int = if (pc < 0) 0 else pc.coerceIn(0, 100) * 100

    /** Rueda verde y roja por debajo del 20 % (el mismo umbral que el aviso de batería baja), como el widget del iPhone. */
    fun rojo(pc: Int) = pc in 0 until AvisosBateria.UMBRAL
    private fun aro(pc: Int, conectado: Boolean) = when {
        !conectado -> R.drawable.w_aro_gris
        rojo(pc) -> R.drawable.w_aro_rojo
        else -> R.drawable.w_aro_verde
    }

    /** v1.4.1: con los AirPods desconectados del móvil el widget se pone en gris oscuro (última batería conocida, apagada). */
    private fun vistas(ctx: Context, layout: Int, p: Pods?, modelo: Int, conectado: Boolean): RemoteViews {
        val v = RemoteViews(ctx.packageName, layout)
        v.setInt(R.id.wRaiz, "setBackgroundResource", if (conectado) R.drawable.widget_fondo else R.drawable.widget_fondo_apagado)
        val texto = ctx.getColor(if (conectado) R.color.widget_texto else R.color.widget_apagado_texto)
        val texto2 = ctx.getColor(if (conectado) R.color.widget_texto2 else R.color.widget_apagado_texto)
        val dib = Dibujos.de(modelo)
        val unico = p?.unico == true || Apple.modelo(modelo)?.doble == false
        fun celda(x: Celda, pc: Int, carga: Boolean, dibujo: Int?, visible: Boolean, nombre: String) {
            v.setViewVisibility(x.celda, if (visible && dibujo != null) View.VISIBLE else View.GONE)
            if (!visible || dibujo == null) return
            v.setImageViewResource(x.dib, dibujo)
            v.setImageViewResource(x.arco, aro(pc, conectado))
            v.setInt(x.dib, "setImageAlpha", if (conectado) 255 else 110)
            v.setTextColor(x.pc, texto)
            v.setInt(x.arco, "setImageLevel", nivel(pc))
            v.setViewVisibility(x.rayo, if (carga && conectado) View.VISIBLE else View.GONE)
            v.setTextViewText(x.pc, if (pc < 0) "–" else "$pc %")
            v.setContentDescription(x.celda, "$nombre: " + (if (pc < 0) "sin dato" else "$pc %") +
                (if (carga && conectado) ", cargando" else "") + if (conectado) "" else ", desconectados")
        }
        celda(Celda.IZQ, p?.izq ?: -1, p?.izqCarga == true, dib.izq, true, if (unico) "Batería" else "Izquierdo")
        celda(Celda.DER, p?.der ?: -1, p?.derCarga == true, dib.der, !unico, "Derecho")
        celda(Celda.CAJA, p?.caja ?: -1, p?.cajaCarga == true, dib.caja, !unico, "Caja")
        v.setTextViewText(R.id.wModelo, if (modelo == 0) "Mis AirPods" else Apple.nombreModelo(modelo))
        v.setTextViewText(R.id.wHora, (if (conectado) "" else "Desconectados · ") + if (p == null) "Abre la caja" else {
            val dia = if (System.currentTimeMillis() - p.t > 20 * 3600_000L) "EEE HH:mm" else "HH:mm"
            SimpleDateFormat(dia, Locale("es", "ES")).format(Date(p.t))
        })
        v.setTextColor(R.id.wModelo, texto2)
        v.setTextColor(R.id.wHora, texto2)
        v.setOnClickPendingIntent(R.id.wRaiz, Avisos.abrirApp(ctx))
        return v
    }

    private enum class Celda(val celda: Int, val arco: Int, val dib: Int, val rayo: Int, val pc: Int) {
        IZQ(R.id.wCeldaIzq, R.id.wArcoIzq, R.id.wDibIzq, R.id.wRayoIzq, R.id.wPcIzq),
        DER(R.id.wCeldaDer, R.id.wArcoDer, R.id.wDibDer, R.id.wRayoDer, R.id.wPcDer),
        CAJA(R.id.wCeldaCaja, R.id.wArcoCaja, R.id.wDibCaja, R.id.wRayoCaja, R.id.wPcCaja),
    }

    private fun layout(f: Forma) = when (f) {
        Forma.FILA -> R.layout.widget_fila
        Forma.PEQUENO -> R.layout.widget_pequeno
        Forma.ANCHO -> R.layout.widget
    }

    /** v1.4.1: la notificación fija con la batería usa la misma fila de ruedas que el widget (sin tarjeta: la pone el sistema). */
    fun notificacion(ctx: Context, p: Pods?): RemoteViews {
        val v = vistas(ctx, R.layout.widget_fila, p, Dibujos.modeloQueSeVe(Estado.get(ctx), p), true)
        v.setInt(R.id.wRaiz, "setBackgroundColor", 0)
        v.setViewPadding(R.id.wRaiz, 0, 0, 0, 0)
        return v
    }

    fun pintar(ctx: Context, m: AppWidgetManager, ids: IntArray) {
        val e = Estado.get(ctx)
        val p = e.ultimo
        val modelo = Dibujos.modeloQueSeVe(e, p)
        val con = e.conectado
        ids.forEach { id ->
            val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Android 12+: el sistema elige el aspecto que cabe en el tamaño real (y lo cambia solo al redimensionar).
                RemoteViews(mapOf(
                    SizeF(220f, 60f) to vistas(ctx, R.layout.widget_fila, p, modelo, con),
                    SizeF(110f, 110f) to vistas(ctx, R.layout.widget_pequeno, p, modelo, con),
                    SizeF(220f, 115f) to vistas(ctx, R.layout.widget, p, modelo, con),
                ))
            } else {
                val o = m.getAppWidgetOptions(id)
                val f = forma(o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT))
                vistas(ctx, layout(f), p, modelo, con)
            }
            runCatching { m.updateAppWidget(id, v) }
        }
    }
}
