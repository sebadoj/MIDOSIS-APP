package uy.midosis.guardian

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.LinearLayout

/** Solo en la versión de prueba del emulador: cargar la conexión sin escribirla. No está en el APK que se instala. */
class Prueba : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val d = Datos.de(c)
        i.getStringExtra("url")?.let { d.url = it }; i.getStringExtra("clave")?.let { d.clave = it }
        i.getStringExtra("rol")?.let { d.rol = it; d.avisoT = 0 }; if (i.hasExtra("soloCopia")) d.soloCopia = i.getBooleanExtra("soloCopia", false)
        i.getStringExtra("crono")?.let { Cronos.programar(c, it, System.currentTimeMillis() + i.getIntExtra("seg", 30) * 1000L, "PRUEBA $it", "Cuenta de prueba") }
        if (i.hasExtra("sinDatos")) d.prefs = d.prefs.copy(sinDatos = i.getIntExtra("sinDatos", 30))
        if (i.hasExtra("desde")) { d.nocheDesde = i.getIntExtra("desde", 0); d.nocheHasta = i.getIntExtra("hasta", 0) }
        i.getStringExtra("tonoDia")?.let { d.ponerTono("dia", it, ""); java.io.File(c.createDeviceProtectedStorageContext().filesDir, "tono-dia").delete() }
        if (i.getBooleanExtra("delTelefono", false)) kotlin.concurrent.thread { Tonos.delTelefono(c, android.media.RingtoneManager.TYPE_ALARM).firstOrNull()?.let { Tonos.elegir(c, "noche", it); Tonos.elegir(c, "dia", it) } }
        if (i.getBooleanExtra("noche", false)) { d.nocheDia = ""; Noche.revisar(c, true) }
        i.getStringExtra("propio")?.let { val (l, u) = it.split(","); kotlin.concurrent.thread { Tonos.elegir(c, l, Tono(u, u)) } }
        if (i.getBooleanExtra("olvidar", false)) { d.lectura = null; d.guardarAvisado(HashMap()) }
        if (i.getBooleanExtra("atender", false)) Alarma.atender(c)
    }
}

/** Muestra el widget en sus dos tamaños, para la captura. */
class WidgetPrueba : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val k = resources.displayMetrics.density
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding((20 * k).toInt(), (90 * k).toInt(), (20 * k).toInt(), 0); setBackgroundColor(0xFF8FB6D8.toInt())
            for ((dis, w, h) in listOf(Triple(R.layout.widget, 150, 76), Triple(R.layout.widget_grafico, 330, 160))) {
                val f = FrameLayout(this@WidgetPrueba); f.addView(Widget.vista(applicationContext, dis).apply(applicationContext, f))
                addView(f, LinearLayout.LayoutParams((w * k).toInt(), (h * k).toInt()).apply { topMargin = (24 * k).toInt() })
            }
        })
    }
}
