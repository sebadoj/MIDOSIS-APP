package uy.midosis.guardian

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.PowerManager

/** Sin estos permisos las alarmas no son confiables. */
object Permisos {
    fun notificaciones(c: Context) = nm(c).areNotificationsEnabled()
    fun bateria(c: Context) = c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)
    fun pantalla(c: Context) = Build.VERSION.SDK_INT < 34 || nm(c).canUseFullScreenIntent()
    fun exactas(c: Context) = Build.VERSION.SDK_INT < 31 || c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    /** Apagados a mano en los ajustes del teléfono: los registros no se verían, y nada lo diría */
    fun registros(c: Context) = Datos.de(c).rol != "familia" || Avisos.CANALES_REGISTROS.all { nm(c).getNotificationChannel(it)?.importance != NotificationManager.IMPORTANCE_NONE }
    fun falta(c: Context) = !(notificaciones(c) && registros(c) && bateria(c) && pantalla(c) && exactas(c))
    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)
}
