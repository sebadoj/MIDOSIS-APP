package uy.midosis.guardian

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder

/**
 * Mientras suena, la alarma es la notificación de un servicio propio. Android 16 junta en un grupo los avisos sueltos de una app y
 * a los del grupo les saca la pantalla completa; a los de un servicio en marcha, no.
 */
class AlarmaService : Service() {
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        yo = this; ultimo = id
        val a = Alarma.activa // si ya la atendieron, igual hay que mostrarse un instante: Android lo exige
        val n = if (a != null) Avisos.alarma(this, a.k, a.l, true) else Avisos.fijo(this)
        if (android.os.Build.VERSION.SDK_INT >= 34) startForeground(Avisos.ALARMA, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(Avisos.ALARMA, n)
        if (a == null) irse()
        return START_NOT_STICKY
    }
    private var ultimo = 0
    /** Con el número del último pedido: si justo llega otra alarma, no se va. */
    private fun irse() { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(ultimo) }
    override fun onDestroy() { if (yo === this) yo = null; super.onDestroy() }
    companion object {
        fun mostrar(c: Context) {
            try { c.startForegroundService(Intent(c, AlarmaService::class.java)) }
            catch (e: Exception) { Datos.de(c).anotar("Alarma sin servicio: ${e.javaClass.simpleName}"); Alarma.activa?.let { Avisos.nm(c).notify(Avisos.ALARMA, Avisos.alarma(c, it.k, it.l, true)) } }
        }
        @Volatile private var yo: AlarmaService? = null
        fun sacar() { yo?.irse() }
    }
}
