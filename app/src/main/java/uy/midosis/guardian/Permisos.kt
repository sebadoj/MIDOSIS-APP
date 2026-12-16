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
    fun falta(c: Context) = !(notificaciones(c) && bateria(c) && pantalla(c) && exactas(c))
    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)
}
