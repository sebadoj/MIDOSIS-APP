package uy.midosis.guardian

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews

class Widget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { actualizar(c) }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) { actualizar(c) }

    companion object {
        fun actualizar(c: Context) {
            // Antes del primer desbloqueo tras un reinicio no hay widgets: preguntar daría error
            if (!c.getSystemService(android.os.UserManager::class.java).isUserUnlocked) return
            val m = AppWidgetManager.getInstance(c) ?: return
            val ids = m.getAppWidgetIds(ComponentName(c, Widget::class.java))
            if (ids.isEmpty()) return
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                m.updateAppWidget(ids, RemoteViews(mapOf(SizeF(90f, 40f) to vista(c, R.layout.widget), SizeF(200f, 100f) to vista(c, R.layout.widget_grafico))))
            } else for (id in ids) {
                val o = m.getAppWidgetOptions(id)
                val grande = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) >= 200 && o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) >= 100
                m.updateAppWidget(id, vista(c, if (grande) R.layout.widget_grafico else R.layout.widget))
            }
        }

        fun vista(c: Context, dis: Int): RemoteViews {
            val d = Datos.de(c); val l = d.lectura; val ahora = d.ahora(); val e = Evaluador.estado(l, ahora); val v = RemoteViews(c.packageName, dis)
            v.setInt(R.id.w_raiz, "setBackgroundResource", when (e) { "ok" -> R.drawable.w_ok; "alta" -> R.drawable.w_alta; "baja" -> R.drawable.w_baja; else -> R.drawable.w_vieja })
            v.setOnClickPendingIntent(R.id.w_raiz, Avisos.abrirApp(c))
            if (l == null) {
                v.setTextViewText(R.id.w_valor, "---"); v.setTextViewText(R.id.w_estado, if (d.conectado) "Sin lecturas" else "Sin conectar"); v.setViewVisibility(R.id.w_edad, View.GONE)
            } else {
                // Vieja: no se muestra el número como si fuera el de ahora
                v.setTextViewText(R.id.w_valor, if (e == "vieja") "---" else "${Evaluador.valor(l)} ${Evaluador.flecha(l.tr)}")
                v.setTextViewText(R.id.w_estado, when (e) { "vieja" -> "Sin datos"; "baja" -> "BAJA"; "alta" -> "ALTA"; else -> "En rango" })
                v.setViewVisibility(R.id.w_edad, View.VISIBLE)
                v.setChronometer(R.id.w_edad, SystemClock.elapsedRealtime() - (ahora - l.t).coerceAtLeast(0), "hace %s", true)
                v.setContentDescription(R.id.w_raiz, if (e == "vieja") "Sin datos del sensor" else "Glucosa ${Evaluador.valor(l)}")
            }
            if (dis == R.layout.widget_grafico) v.setImageViewBitmap(R.id.w_graf, grafico(d.puntos(ahora - 3 * 60 * Evaluador.MIN), ahora - 3 * 60 * Evaluador.MIN, ahora, 640, 220, Color.WHITE, 0x33FFFFFF, 5f))
            return v
        }

        /** Curva con la franja 70–180. Más de 21 minutos sin lecturas se ve como hueco. */
        fun grafico(p: List<Pair<Long, Int>>, ini: Long, fin: Long, w: Int, h: Int, linea: Int, franja: Int, grosor: Float): Bitmap {
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val k = Canvas(b)
            val max = maxOf(250, (p.maxOfOrNull { it.second } ?: 0) + 15).toFloat(); val min = 40f
            fun x(t: Long) = (t - ini).toFloat() / (fin - ini) * (w - 24) + 8
            fun y(v: Int) = 8 + (max - v.toFloat().coerceIn(min, max)) / (max - min) * (h - 16)
            k.drawRoundRect(0f, y(180), w.toFloat(), y(70), 8f, 8f, Paint().apply { color = franja })
            val pt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = linea; strokeWidth = grosor; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
            val relleno = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = linea }
            val c = Path(); var ant = 0L
            p.forEachIndexed { i, (t, v) ->
                val suelto = (i == 0 || t - ant > 21 * Evaluador.MIN) && (i == p.lastIndex || p[i + 1].first - t > 21 * Evaluador.MIN)
                if (i == 0 || t - ant > 21 * Evaluador.MIN) c.moveTo(x(t), y(v)) else c.lineTo(x(t), y(v))
                if (suelto) k.drawCircle(x(t), y(v), grosor * .7f, relleno)
                ant = t
            }
            k.drawPath(c, pt)
            p.lastOrNull()?.let { k.drawCircle(x(it.first), y(it.second), grosor * 1.7f, relleno) }
            return b
        }
    }
}
