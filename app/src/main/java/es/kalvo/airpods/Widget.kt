package es.kalvo.airpods

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Widget de escritorio: caja, izquierdo y derecho, con la hora del dato (no «hace X»: asi no se queda viejo). */
class AirPodsWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) { Widget.pintar(ctx, m, ids) }
}

object Widget {
    fun actualizar(ctx: Context) {
        val m = AppWidgetManager.getInstance(ctx)
        val ids = m.getAppWidgetIds(ComponentName(ctx, AirPodsWidget::class.java))
        if (ids.isNotEmpty()) pintar(ctx, m, ids)
    }

    private fun pc(n: Int) = if (n < 0) "?" else "$n %"

    fun pintar(ctx: Context, m: AppWidgetManager, ids: IntArray) {
        val p = Estado.get(ctx).ultimo
        val v = RemoteViews(ctx.packageName, R.layout.widget)
        if (p == null) {
            v.setTextViewText(R.id.wIzq, "–"); v.setTextViewText(R.id.wDer, "–"); v.setTextViewText(R.id.wCaja, "–")
            v.setTextViewText(R.id.wHora, "Abre la tapa cerca del móvil")
        } else {
            v.setTextViewText(R.id.wIzq, pc(p.izq)); v.setTextViewText(R.id.wDer, pc(p.der)); v.setTextViewText(R.id.wCaja, pc(p.caja))
            v.setTextViewText(R.id.wLIzq, "Izq." + if (p.izqCarga) " · carga" else "")
            v.setTextViewText(R.id.wLDer, "Der." + if (p.derCarga) " · carga" else "")
            v.setTextViewText(R.id.wLCaja, "Caja" + if (p.cajaCarga) " · carga" else "")
            val dia = if (System.currentTimeMillis() - p.t > 20 * 3600_000L) "EEE HH:mm" else "HH:mm"
            v.setTextViewText(R.id.wHora, "Dato de las " + SimpleDateFormat(dia, Locale("es", "ES")).format(Date(p.t)))
        }
        v.setOnClickPendingIntent(R.id.wRaiz, Avisos.abrirApp(ctx))
        ids.forEach { m.updateAppWidget(it, v) }
    }
}
